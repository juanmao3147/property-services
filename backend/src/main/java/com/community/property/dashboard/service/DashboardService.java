package com.community.property.dashboard.service;

import com.community.property.common.constant.LabelMaps;
import com.community.property.common.exception.BusinessException;
import com.community.property.dashboard.dto.DashboardRows;
import com.community.property.dashboard.dto.DashboardVO;
import com.community.property.dashboard.mapper.DashboardMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 统计看板聚合服务。
 *
 * <p>口径（docs/API.md 第 10 节）：</p>
 * <ul>
 *     <li>报修、诉求、公告按 created_at 过滤；费用按账期 period 所在月份（含首尾月）过滤；</li>
 *     <li>基础量（小区/楼栋/房屋/业主）与大修基金为当前时点全量口径，受 communityId 影响、不受日期影响；</li>
 *     <li>凡是可由原始聚合值推导的指标（repairOpen、billAmountUnpaid、collectionRate、balanced 等）
 *         均在服务层统一计算，保证总览与分小区/分账期口径一致；</li>
 *     <li>金额保留 2 位小数（HALF_UP），比率 = 分子 / 分母 * 100，分母为 0 时取 0.00。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter STRICT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private static final int DEFAULT_RANGE_DAYS = 30;
    private static final int MAX_RANGE_DAYS = 366;

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");
    private static final BigDecimal BALANCE_TOLERANCE = new BigDecimal("0.005");

    private static final int MAX_CACHE_ENTRIES = 64;

    private final DashboardMapper dashboardMapper;
    private final ConcurrentMap<String, CacheEntry> dashboardCache = new ConcurrentHashMap<>();
    private final Object dashboardCacheLock = new Object();

    /**
     * 看板聚合缓存 TTL（秒）。24 条聚合 SQL 在高并发下会放大数据库压力；短 TTL 缓存 +
     * single-flight 首次计算 + stale-while-revalidate 异步刷新，保证 500 并发用户场景下
     * 的尾延迟稳定（过期后先返回上一版数据并后台刷新，数据最多滞后数秒）。
     * 测试 profile 设为 0 关闭缓存，保证集成断言实时一致。
     */
    @Value("${app.dashboard.cache-seconds:3}")
    private long cacheSeconds = 3L;

    /** 单一后台刷新线程：同一 key 通过 refreshing 标志保证至多一个刷新任务。 */
    private final ExecutorService refreshExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "dashboard-cache-refresh");
        thread.setDaemon(true);
        return thread;
    });

    @PreDestroy
    public void shutdownRefreshExecutor() {
        refreshExecutor.shutdownNow();
    }

    public DashboardVO getDashboard(Long communityId, String startDateText, String endDateText) {
        DateRange range = resolveRange(startDateText, endDateText);
        long ttlMs = cacheSeconds * 1000L;
        if (ttlMs <= 0) {
            return computeDashboard(communityId, range);
        }
        String cacheKey = (communityId == null ? "all" : communityId) + "|" + range.startDate() + "|" + range.endDate();
        CacheEntry entry = dashboardCache.get(cacheKey);
        if (entry != null) {
            if (entry.expiresAt <= System.currentTimeMillis()) {
                triggerAsyncRefresh(cacheKey, entry, communityId, range, ttlMs);
            }
            return entry.value;
        }
        // 首次加载 single-flight：同一筛选条件只允许一个请求计算，其余请求等待后复用结果。
        synchronized (dashboardCacheLock) {
            entry = dashboardCache.get(cacheKey);
            if (entry != null) {
                if (entry.expiresAt <= System.currentTimeMillis()) {
                    triggerAsyncRefresh(cacheKey, entry, communityId, range, ttlMs);
                }
                return entry.value;
            }
            DashboardVO vo = computeDashboard(communityId, range);
            long now = System.currentTimeMillis();
            if (dashboardCache.size() >= MAX_CACHE_ENTRIES) {
                final long evictBefore = now;
                dashboardCache.entrySet().removeIf(e -> e.getValue().expiresAt <= evictBefore);
                if (dashboardCache.size() >= MAX_CACHE_ENTRIES) {
                    dashboardCache.clear();
                }
            }
            entry = new CacheEntry(vo, now + ttlMs);
            dashboardCache.put(cacheKey, entry);
            return vo;
        }
    }

    /**
     * 缓存过期后立即返回旧值（调用方不阻塞），后台单线程刷新；刷新失败保留旧值并短暂退避。
     */
    private void triggerAsyncRefresh(String cacheKey, CacheEntry entry, Long communityId, DateRange range, long ttlMs) {
        if (!entry.refreshing.compareAndSet(false, true)) {
            return;
        }
        try {
            refreshExecutor.execute(() -> {
                try {
                    DashboardVO fresh = computeDashboard(communityId, range);
                    entry.value = fresh;
                    entry.expiresAt = System.currentTimeMillis() + ttlMs;
                } catch (Exception ex) {
                    log.warn("Dashboard cache refresh failed, keep stale snapshot: {}", ex.getMessage());
                    entry.expiresAt = System.currentTimeMillis() + 1000L;
                } finally {
                    entry.refreshing.set(false);
                }
            });
        } catch (Exception ex) {
            entry.refreshing.set(false);
            log.warn("Dashboard cache refresh rejected: {}", ex.getMessage());
        }
    }

    private DashboardVO computeDashboard(Long communityId, DateRange range) {
        List<DashboardRows.Community> communities = dashboardMapper.selectCommunities(communityId);

        DashboardVO vo = new DashboardVO();
        vo.setFilters(new DashboardVO.Filters(communityId, range.startDate(), range.endDate()));

        DashboardVO.Overview overview = new DashboardVO.Overview();
        overview.setCommunityCount((long) communities.size());
        overview.setBuildingCount(dashboardMapper.countBuildings(communityId));
        overview.setRoomCount(dashboardMapper.countRooms(communityId));
        overview.setOwnerCount(dashboardMapper.countOwners(communityId));
        fillRepairOverview(overview, communityId, range);
        fillAppealOverview(overview, communityId, range);
        fillBillOverview(overview, communityId, range);
        fillAnnouncementOverview(overview, communityId, range);
        fillFundOverview(overview, communityId);
        vo.setOverview(overview);

        LocalDateTime startTime = range.startTime();
        LocalDateTime endTimeExclusive = range.endTimeExclusive();

        vo.setRepairStatusDistribution(toStatusItems(
                dashboardMapper.selectRepairStatusDistribution(communityId, startTime, endTimeExclusive),
                LabelMaps.REPAIR_STATUS));
        vo.setRepairTrend(buildTrend(range,
                dashboardMapper.selectRepairCreatedByDate(communityId, startTime, endTimeExclusive),
                dashboardMapper.selectRepairCompletedByDate(communityId, startTime, endTimeExclusive)));
        vo.setRepairCategoryDistribution(toCategoryItems(
                dashboardMapper.selectRepairCategoryDistribution(communityId, startTime, endTimeExclusive)));
        vo.setAppealStatusDistribution(toStatusItems(
                dashboardMapper.selectAppealStatusDistribution(communityId, startTime, endTimeExclusive),
                LabelMaps.APPEAL_STATUS));
        vo.setAppealTypeDistribution(toTypeItems(
                dashboardMapper.selectAppealTypeDistribution(communityId, startTime, endTimeExclusive),
                LabelMaps.APPEAL_TYPE));
        vo.setAppealTrend(buildTrend(range,
                dashboardMapper.selectAppealCreatedByDate(communityId, startTime, endTimeExclusive),
                dashboardMapper.selectAppealCompletedByDate(communityId, startTime, endTimeExclusive)));
        vo.setFeeCollectionByPeriod(toFeePeriodItems(
                dashboardMapper.selectFeeCollectionByPeriod(communityId, range.startPeriod(), range.endPeriod())));
        vo.setFeeStatusDistribution(toFeeStatusItems(
                dashboardMapper.selectFeeStatusDistribution(communityId, range.startPeriod(), range.endPeriod())));
        vo.setFeeTypeDistribution(toFeeTypeItems(
                dashboardMapper.selectFeeTypeDistribution(communityId, range.startPeriod(), range.endPeriod())));
        vo.setAnnouncementByCommunity(toAnnouncementCommunityItems(
                dashboardMapper.selectAnnouncementByCommunity(communityId, startTime, endTimeExclusive)));
        vo.setRepairByCommunity(toRepairCommunityItems(
                dashboardMapper.selectRepairByCommunity(communityId, startTime, endTimeExclusive)));
        vo.setAppealByCommunity(toAppealCommunityItems(
                dashboardMapper.selectAppealByCommunity(communityId, startTime, endTimeExclusive)));
        vo.setFeeByCommunity(toFeeCommunityItems(
                dashboardMapper.selectFeeByCommunity(communityId, range.startPeriod(), range.endPeriod())));
        return vo;
    }

    // ==================== 日期解析与校验 ====================

    private DateRange resolveRange(String startDateText, String endDateText) {
        LocalDate today = LocalDate.now(ZONE);
        LocalDate startDate = parseDate(startDateText, "startDate");
        LocalDate endDate = parseDate(endDateText, "endDate");

        if (endDate == null) {
            endDate = today;
        }
        if (startDate == null) {
            startDate = endDate.minusDays(DEFAULT_RANGE_DAYS - 1L);
        }
        if (startDate.isAfter(endDate)) {
            throw BusinessException.badRequest("开始日期不能晚于结束日期");
        }
        long inclusiveDays = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (inclusiveDays > MAX_RANGE_DAYS) {
            throw BusinessException.badRequest("查询日期跨度不能超过 366 天");
        }
        return new DateRange(startDate, endDate,
                startDate.atStartOfDay(),
                endDate.plusDays(1).atStartOfDay(),
                YearMonth.from(startDate).toString(),
                YearMonth.from(endDate).toString());
    }

    /** 严格解析 yyyy-MM-dd；空串视为未传。 */
    private LocalDate parseDate(String text, String field) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text, STRICT_DATE);
        } catch (DateTimeParseException ex) {
            throw BusinessException.badRequest(field + " 格式不正确，应为 yyyy-MM-dd");
        }
    }

    // ==================== 概览 ====================

    private void fillRepairOverview(DashboardVO.Overview overview, Long communityId, DateRange range) {
        DashboardRows.RepairOverview row = dashboardMapper.selectRepairOverview(
                communityId, range.startTime(), range.endTimeExclusive());
        long total = nvl(row == null ? null : row.getTotal());
        long evaluated = nvl(row == null ? null : row.getEvaluated());
        overview.setRepairTotal(total);
        overview.setRepairEvaluated(evaluated);
        overview.setRepairOpen(total - evaluated);
        overview.setRepairOverdue(nvl(row == null ? null : row.getOverdue()));
        overview.setAvgEvaluationScore(money(row == null ? null : row.getAvgEvaluationScore()));
    }

    private void fillAppealOverview(DashboardVO.Overview overview, Long communityId, DateRange range) {
        DashboardRows.AppealOverview row = dashboardMapper.selectAppealOverview(
                communityId, range.startTime(), range.endTimeExclusive());
        long total = nvl(row == null ? null : row.getTotal());
        long completed = nvl(row == null ? null : row.getCompleted());
        overview.setAppealTotal(total);
        overview.setAppealCompleted(completed);
        overview.setAppealOpen(total - completed);
        overview.setAppealSuperviseTotal(nvl(row == null ? null : row.getSuperviseTotal()));
    }

    private void fillBillOverview(DashboardVO.Overview overview, Long communityId, DateRange range) {
        DashboardRows.BillOverview row = dashboardMapper.selectBillOverview(
                communityId, range.startPeriod(), range.endPeriod());
        BigDecimal totalAmount = money(row == null ? null : row.getAmountTotal());
        BigDecimal paidAmount = money(row == null ? null : row.getAmountPaid());
        overview.setBillTotal(nvl(row == null ? null : row.getTotal()));
        overview.setBillAmountTotal(totalAmount);
        overview.setBillAmountPaid(paidAmount);
        overview.setBillAmountUnpaid(money(totalAmount.subtract(paidAmount)));
        overview.setCollectionRate(rate(paidAmount, totalAmount));
        overview.setOverdueBillCount(nvl(row == null ? null : row.getOverdueCount()));
        overview.setOverdueAmount(money(row == null ? null : row.getOverdueAmount()));
    }

    private void fillAnnouncementOverview(DashboardVO.Overview overview, Long communityId, DateRange range) {
        DashboardRows.AnnouncementOverview row = dashboardMapper.selectAnnouncementOverview(
                communityId, range.startTime(), range.endTimeExclusive());
        overview.setAnnouncementTotal(nvl(row == null ? null : row.getTotal()));
        overview.setAnnouncementPublished(nvl(row == null ? null : row.getPublished()));
        overview.setAnnouncementViewTotal(nvl(row == null ? null : row.getViewTotal()));
    }

    private void fillFundOverview(DashboardVO.Overview overview, Long communityId) {
        DashboardRows.FundOverview row = dashboardMapper.selectFundOverview(communityId);
        BigDecimal deposit = money(row == null ? null : row.getDepositTotal());
        BigDecimal expenditure = money(row == null ? null : row.getExpenditureTotal());
        BigDecimal balance = money(row == null ? null : row.getBalance());
        overview.setFundDepositTotal(deposit);
        overview.setFundExpenditureTotal(expenditure);
        overview.setFundBalance(balance);
        BigDecimal difference = deposit.subtract(expenditure).subtract(balance);
        overview.setFundBalanced(difference.abs().compareTo(BALANCE_TOLERANCE) < 0);
    }

    // ==================== 分布/趋势/账期 ====================

    private List<DashboardVO.StatusCountItem> toStatusItems(List<DashboardRows.StatusCount> rows,
                                                            Map<String, String> labelMap) {
        List<DashboardVO.StatusCountItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.StatusCount row : rows) {
            items.add(new DashboardVO.StatusCountItem(row.getStatus(),
                    LabelMaps.label(labelMap, row.getStatus()), nvl(row.getCount())));
        }
        return items;
    }

    private List<DashboardVO.CategoryCountItem> toCategoryItems(List<DashboardRows.CategoryCount> rows) {
        List<DashboardVO.CategoryCountItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.CategoryCount row : rows) {
            items.add(new DashboardVO.CategoryCountItem(row.getCategory(), nvl(row.getCount())));
        }
        return items;
    }

    private List<DashboardVO.TypeCountItem> toTypeItems(List<DashboardRows.TypeCount> rows,
                                                        Map<String, String> labelMap) {
        List<DashboardVO.TypeCountItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.TypeCount row : rows) {
            items.add(new DashboardVO.TypeCountItem(row.getType(),
                    LabelMaps.label(labelMap, row.getType()), nvl(row.getCount())));
        }
        return items;
    }

    /** 生成覆盖日期范围内每一天的趋势序列（无数据补 0，按日期升序）。 */
    private List<DashboardVO.TrendPoint> buildTrend(DateRange range,
                                                    List<DashboardRows.DateCount> createdRows,
                                                    List<DashboardRows.DateCount> completedRows) {
        Map<LocalDate, Long> createdByDate = indexByDate(createdRows);
        Map<LocalDate, Long> completedByDate = indexByDate(completedRows);
        List<DashboardVO.TrendPoint> points = new ArrayList<>(range.days());
        for (LocalDate day = range.startDate(); !day.isAfter(range.endDate()); day = day.plusDays(1)) {
            points.add(new DashboardVO.TrendPoint(day,
                    createdByDate.getOrDefault(day, 0L),
                    completedByDate.getOrDefault(day, 0L)));
        }
        return points;
    }

    private Map<LocalDate, Long> indexByDate(List<DashboardRows.DateCount> rows) {
        Map<LocalDate, Long> result = new HashMap<>();
        for (DashboardRows.DateCount row : rows) {
            if (row.getDate() != null) {
                result.merge(row.getDate(), nvl(row.getCount()), Long::sum);
            }
        }
        return result;
    }

    private List<DashboardVO.FeeCollectionPeriodItem> toFeePeriodItems(List<DashboardRows.FeePeriod> rows) {
        List<DashboardVO.FeeCollectionPeriodItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.FeePeriod row : rows) {
            BigDecimal totalAmount = money(row.getTotalAmount());
            BigDecimal paidAmount = money(row.getPaidAmount());
            items.add(new DashboardVO.FeeCollectionPeriodItem(row.getPeriod(),
                    nvl(row.getBillCount()),
                    totalAmount,
                    paidAmount,
                    money(totalAmount.subtract(paidAmount)),
                    rate(paidAmount, totalAmount)));
        }
        return items;
    }

    private List<DashboardVO.FeeStatusItem> toFeeStatusItems(List<DashboardRows.FeeStatus> rows) {
        List<DashboardVO.FeeStatusItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.FeeStatus row : rows) {
            items.add(new DashboardVO.FeeStatusItem(row.getStatus(),
                    LabelMaps.label(LabelMaps.BILL_STATUS, row.getStatus()),
                    nvl(row.getCount()),
                    money(row.getAmount())));
        }
        return items;
    }

    private List<DashboardVO.FeeTypeItem> toFeeTypeItems(List<DashboardRows.FeeType> rows) {
        List<DashboardVO.FeeTypeItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.FeeType row : rows) {
            items.add(new DashboardVO.FeeTypeItem(row.getFeeType(),
                    LabelMaps.label(LabelMaps.FEE_TYPE, row.getFeeType()),
                    nvl(row.getCount()),
                    money(row.getAmount())));
        }
        return items;
    }

    // ==================== 按小区统计 ====================

    private List<DashboardVO.AnnouncementCommunityItem> toAnnouncementCommunityItems(
            List<DashboardRows.AnnouncementCommunity> rows) {
        List<DashboardVO.AnnouncementCommunityItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.AnnouncementCommunity row : rows) {
            items.add(new DashboardVO.AnnouncementCommunityItem(row.getCommunityId(), row.getCommunityName(),
                    nvl(row.getTotal()), nvl(row.getPublished()), nvl(row.getViewCount())));
        }
        return items;
    }

    private List<DashboardVO.RepairCommunityItem> toRepairCommunityItems(
            List<DashboardRows.RepairCommunity> rows) {
        List<DashboardVO.RepairCommunityItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.RepairCommunity row : rows) {
            long total = nvl(row.getTotal());
            long evaluated = nvl(row.getEvaluated());
            items.add(new DashboardVO.RepairCommunityItem(row.getCommunityId(), row.getCommunityName(),
                    total, total - evaluated, nvl(row.getOverdue()), evaluated));
        }
        return items;
    }

    private List<DashboardVO.AppealCommunityItem> toAppealCommunityItems(
            List<DashboardRows.AppealCommunity> rows) {
        List<DashboardVO.AppealCommunityItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.AppealCommunity row : rows) {
            long total = nvl(row.getTotal());
            long completed = nvl(row.getCompleted());
            items.add(new DashboardVO.AppealCommunityItem(row.getCommunityId(), row.getCommunityName(),
                    total, total - completed, completed));
        }
        return items;
    }

    private List<DashboardVO.FeeCommunityItem> toFeeCommunityItems(List<DashboardRows.FeeCommunity> rows) {
        List<DashboardVO.FeeCommunityItem> items = new ArrayList<>(rows.size());
        for (DashboardRows.FeeCommunity row : rows) {
            BigDecimal totalAmount = money(row.getTotalAmount());
            BigDecimal paidAmount = money(row.getPaidAmount());
            items.add(new DashboardVO.FeeCommunityItem(row.getCommunityId(), row.getCommunityName(),
                    nvl(row.getBillCount()),
                    totalAmount,
                    paidAmount,
                    money(totalAmount.subtract(paidAmount)),
                    rate(paidAmount, totalAmount),
                    nvl(row.getOverdueCount())));
        }
        return items;
    }

    // ==================== 数值工具 ====================

    private static long nvl(Long value) {
        return value == null ? 0L : value;
    }

    /** 金额/评分统一保留 2 位小数（HALF_UP），null 视作 0.00。 */
    private static BigDecimal money(BigDecimal value) {
        if (value == null) {
            return ZERO_MONEY;
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** 比率 = numerator / denominator * 100，保留 2 位；分母为 0 时返回 0.00。 */
    private static BigDecimal rate(BigDecimal numerator, BigDecimal denominator) {
        if (denominator == null || denominator.signum() == 0) {
            return ZERO_MONEY;
        }
        return numerator.multiply(HUNDRED).divide(denominator, 2, RoundingMode.HALF_UP);
    }

    /** 解析并校验后的日期范围及派生边界值。 */
    private static final class CacheEntry {
        private volatile DashboardVO value;
        private volatile long expiresAt;
        private final AtomicBoolean refreshing = new AtomicBoolean(false);

        private CacheEntry(DashboardVO value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }

    private record DateRange(LocalDate startDate, LocalDate endDate,
                             LocalDateTime startTime, LocalDateTime endTimeExclusive,
                             String startPeriod, String endPeriod) {

        int days() {
            return (int) (ChronoUnit.DAYS.between(startDate, endDate) + 1);
        }
    }
}
