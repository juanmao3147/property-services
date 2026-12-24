package com.community.property.fund.service;

import com.community.property.common.api.PageResult;
import com.community.property.common.exception.BusinessException;
import com.community.property.fund.dto.BuildingRef;
import com.community.property.fund.dto.FundBuildingRow;
import com.community.property.fund.dto.FundDepositCreateRequest;
import com.community.property.fund.dto.FundExpenditureCreateRequest;
import com.community.property.fund.dto.FundQuery;
import com.community.property.fund.entity.FundAccount;
import com.community.property.fund.entity.FundDeposit;
import com.community.property.fund.entity.FundExpenditure;
import com.community.property.fund.mapper.FundAccountMapper;
import com.community.property.fund.mapper.FundBuildingMapper;
import com.community.property.fund.mapper.FundDepositMapper;
import com.community.property.fund.mapper.FundExpenditureMapper;
import com.community.property.fund.vo.BuildingFundVO;
import com.community.property.fund.vo.FundDepositVO;
import com.community.property.fund.vo.FundExpenditureVO;
import com.community.property.fund.vo.FundPublicVO;
import com.community.property.fund.vo.FundReconcileVO;
import com.community.property.fund.vo.FundSummaryVO;
import com.community.property.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 大修基金业务：公示查询、流水分页、缴存/支出登记与对账。
 *
 * <p>核心口径：缴存合计 - 支出合计 = 台账余额（balance 取 fund_accounts，缺失按 0）。
 * depositTotal / expenditureTotal 始终由流水重新汇总，因此人为篡改台账余额会被对账发现。</p>
 */
@Service
@RequiredArgsConstructor
public class FundService {

    private static final BigDecimal TOLERANCE = new BigDecimal("0.005");

    private final FundBuildingMapper buildingMapper;
    private final FundDepositMapper depositMapper;
    private final FundExpenditureMapper expenditureMapper;
    private final FundAccountMapper accountMapper;

    // ---------------------------------------------------------------- 公示

    /**
     * 公共公示：无需登录。
     * summary / deposits / expenditures 受 communityId + buildingId 过滤；
     * buildings 始终为 communityId 范围内的全部楼栋（未传 communityId 则全部）。
     */
    @Transactional(readOnly = true)
    public FundPublicVO getPublicFund(Long communityId, Long buildingId) {
        LocalDateTime checkedAt = LocalDateTime.now();
        List<FundBuildingRow> rows = buildingMapper.selectBuildingFundRows(communityId, null);
        List<BuildingFundVO> buildings = rows.stream().map(this::toBuildingVO).toList();

        List<FundBuildingRow> summaryRows = buildingId == null
                ? rows
                : rows.stream().filter(row -> buildingId.equals(row.getBuildingId())).toList();

        FundSummaryVO summary = summarize(summaryRows);
        List<FundDepositVO> deposits = depositMapper.selectPublicList(communityId, buildingId);
        List<FundExpenditureVO> expenditures = expenditureMapper.selectPublicList(communityId, buildingId);

        return FundPublicVO.builder()
                .summary(summary)
                .checkedAt(checkedAt)
                .buildings(buildings)
                .deposits(deposits)
                .expenditures(expenditures)
                .build();
    }

    // ---------------------------------------------------------------- 管理端分页

    @Transactional(readOnly = true)
    public PageResult<FundDepositVO> pageDeposits(FundQuery query) {
        FundQuery safe = prepare(query);
        List<FundDepositVO> list = depositMapper.selectPage(safe);
        long total = depositMapper.countPage(safe);
        return PageResult.of(list, total, safe.getPage(), safe.getSize());
    }

    @Transactional(readOnly = true)
    public PageResult<FundExpenditureVO> pageExpenditures(FundQuery query) {
        FundQuery safe = prepare(query);
        List<FundExpenditureVO> list = expenditureMapper.selectPage(safe);
        long total = expenditureMapper.countPage(safe);
        return PageResult.of(list, total, safe.getPage(), safe.getSize());
    }

    // ---------------------------------------------------------------- 登记缴存

    /**
     * 登记缴存：同一事务内初始化/锁定楼栋台账 → 写缴存流水 → 回写台账（缴存合计、余额同步增加）。
     * communityId 一律由 buildingId 推导，不信任前端传值。
     */
    @Transactional(rollbackFor = Exception.class)
    public FundDepositVO createDeposit(FundDepositCreateRequest request) {
        BuildingRef building = requireBuilding(request.getBuildingId());
        BigDecimal amount = scale(request.getAmount());
        FundAccount account = lockOrInitAccount(building.getId(), building.getCommunityId());

        FundDeposit deposit = FundDeposit.builder()
                .communityId(building.getCommunityId())
                .buildingId(building.getId())
                .depositorName(trimToNull(request.getDepositorName()))
                .roomNo(trimToNull(request.getRoomNo()))
                .amount(amount)
                .depositDate(request.getDepositDate())
                .voucherNo(trimToNull(request.getVoucherNo()))
                .remark(trimToNull(request.getRemark()))
                .createdBy(SecurityUtils.currentUserId())
                .createdAt(LocalDateTime.now())
                .build();
        depositMapper.insert(deposit);

        BigDecimal newDepositTotal = scale(account.getDepositTotal()).add(amount);
        BigDecimal newBalance = scale(account.getBalance()).add(amount);
        updateAccount(FundAccount.builder()
                .buildingId(building.getId())
                .depositTotal(scale(newDepositTotal))
                .expenditureTotal(scale(account.getExpenditureTotal()))
                .balance(scale(newBalance))
                .build());

        FundDepositVO vo = depositMapper.findById(deposit.getId());
        if (vo == null) {
            throw new IllegalStateException("大修基金缴存登记失败");
        }
        return vo;
    }

    // ---------------------------------------------------------------- 登记支出

    /**
     * 登记支出：同一事务内初始化/锁定楼栋台账 → 余额校验（不足 409）→ 写支出流水 → 回写台账。
     * 余额校验在台账行锁内进行，并发支出不会出现超支或负余额。
     */
    @Transactional(rollbackFor = Exception.class)
    public FundExpenditureVO createExpenditure(FundExpenditureCreateRequest request) {
        BuildingRef building = requireBuilding(request.getBuildingId());
        BigDecimal amount = scale(request.getAmount());
        FundAccount account = lockOrInitAccount(building.getId(), building.getCommunityId());

        BigDecimal currentBalance = scale(account.getBalance());
        if (currentBalance.compareTo(amount) < 0) {
            throw BusinessException.conflict("大修基金余额不足");
        }

        FundExpenditure expenditure = FundExpenditure.builder()
                .communityId(building.getCommunityId())
                .buildingId(building.getId())
                .projectName(trimToNull(request.getProjectName()))
                .amount(amount)
                .expenseDate(request.getExpenseDate())
                .supplier(trimToNull(request.getSupplier()))
                .description(trimToNull(request.getDescription()))
                .voucherNo(trimToNull(request.getVoucherNo()))
                .createdBy(SecurityUtils.currentUserId())
                .createdAt(LocalDateTime.now())
                .build();
        expenditureMapper.insert(expenditure);

        BigDecimal newExpenditureTotal = scale(account.getExpenditureTotal()).add(amount);
        BigDecimal newBalance = currentBalance.subtract(amount);
        updateAccount(FundAccount.builder()
                .buildingId(building.getId())
                .depositTotal(scale(account.getDepositTotal()))
                .expenditureTotal(scale(newExpenditureTotal))
                .balance(scale(newBalance))
                .build());

        FundExpenditureVO vo = expenditureMapper.findById(expenditure.getId());
        if (vo == null) {
            throw new IllegalStateException("大修基金支出登记失败");
        }
        return vo;
    }

    // ---------------------------------------------------------------- 对账

    /**
     * 对账：重新汇总每栋流水并与 fund_accounts 台账比对；只读，绝不自动改账。
     * 一栋楼不平衡即整体 balanced=false；differenceTotal 为各楼栋 difference 之和。
     */
    @Transactional(readOnly = true)
    public FundReconcileVO reconcile(Long communityId) {
        LocalDateTime checkedAt = LocalDateTime.now();
        List<BuildingFundVO> buildings = buildingMapper.selectBuildingFundRows(communityId, null).stream()
                .map(this::toBuildingVO)
                .toList();

        BigDecimal differenceTotal = buildings.stream()
                .map(BuildingFundVO::getDifference)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        differenceTotal = scale(differenceTotal);

        boolean balanced = buildings.stream().allMatch(BuildingFundVO::isBalanced)
                && isBalanced(differenceTotal);

        return FundReconcileVO.builder()
                .balanced(balanced)
                .differenceTotal(differenceTotal)
                .checkedAt(checkedAt)
                .buildings(buildings)
                .build();
    }

    // ---------------------------------------------------------------- 内部辅助

    private BuildingRef requireBuilding(Long buildingId) {
        BuildingRef building = buildingMapper.findBuildingById(buildingId);
        if (building == null) {
            throw BusinessException.notFound("楼栋不存在");
        }
        return building;
    }

    /**
     * 初始化（若不存在）并锁定台账行。INSERT ... ON DUPLICATE KEY UPDATE 对已存在行加排他锁，
     * 随后的 SELECT ... FOR UPDATE 在同一事务内读取最新台账值；并发登记按楼栋串行化。
     */
    private FundAccount lockOrInitAccount(Long buildingId, Long communityId) {
        accountMapper.initAccount(communityId, buildingId);
        FundAccount account = accountMapper.selectForUpdate(buildingId);
        if (account == null) {
            throw BusinessException.conflict("大修基金台账初始化失败，请稍后重试");
        }
        return account;
    }

    private void updateAccount(FundAccount account) {
        if (accountMapper.updateTotals(account) != 1) {
            throw BusinessException.conflict("大修基金台账更新失败，请稍后重试");
        }
    }

    private FundQuery prepare(FundQuery query) {
        FundQuery safe = query == null ? new FundQuery() : query;
        safe.normalize();
        return safe;
    }

    private BuildingFundVO toBuildingVO(FundBuildingRow row) {
        BigDecimal depositTotal = scale(row.getFlowDepositTotal());
        BigDecimal expenditureTotal = scale(row.getFlowExpenditureTotal());
        BigDecimal balance = scale(row.getLedgerBalance());
        BigDecimal difference = difference(depositTotal, expenditureTotal, balance);

        return BuildingFundVO.builder()
                .buildingId(row.getBuildingId())
                .buildingName(row.getBuildingName())
                .communityId(row.getCommunityId())
                .communityName(row.getCommunityName())
                .depositTotal(depositTotal)
                .expenditureTotal(expenditureTotal)
                .balance(balance)
                .difference(difference)
                .balanced(isBalanced(difference))
                .depositCount(row.getDepositCount() == null ? 0 : row.getDepositCount())
                .expenditureCount(row.getExpenditureCount() == null ? 0 : row.getExpenditureCount())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    private FundSummaryVO summarize(List<FundBuildingRow> rows) {
        BigDecimal depositTotal = BigDecimal.ZERO;
        BigDecimal expenditureTotal = BigDecimal.ZERO;
        BigDecimal balance = BigDecimal.ZERO;
        int depositCount = 0;
        int expenditureCount = 0;
        for (FundBuildingRow row : rows) {
            depositTotal = depositTotal.add(scale(row.getFlowDepositTotal()));
            expenditureTotal = expenditureTotal.add(scale(row.getFlowExpenditureTotal()));
            balance = balance.add(scale(row.getLedgerBalance()));
            depositCount += row.getDepositCount() == null ? 0 : row.getDepositCount();
            expenditureCount += row.getExpenditureCount() == null ? 0 : row.getExpenditureCount();
        }
        depositTotal = scale(depositTotal);
        expenditureTotal = scale(expenditureTotal);
        balance = scale(balance);
        BigDecimal difference = difference(depositTotal, expenditureTotal, balance);

        return FundSummaryVO.builder()
                .depositTotal(depositTotal)
                .expenditureTotal(expenditureTotal)
                .balance(balance)
                .difference(difference)
                .balanced(isBalanced(difference))
                .depositCount(depositCount)
                .expenditureCount(expenditureCount)
                .build();
    }

    private static BigDecimal scale(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal difference(BigDecimal depositTotal, BigDecimal expenditureTotal, BigDecimal balance) {
        return depositTotal.subtract(expenditureTotal).subtract(balance).setScale(2, RoundingMode.HALF_UP);
    }

    private static boolean isBalanced(BigDecimal difference) {
        return difference.abs().compareTo(TOLERANCE) < 0;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
