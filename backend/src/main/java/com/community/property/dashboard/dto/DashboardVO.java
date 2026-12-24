package com.community.property.dashboard.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 统计看板响应对象，字段名与 docs/API.md 第 10 节 DashboardVO 一一对应。
 *
 * <p>金额字段统一保留 2 位小数（HALF_UP），比率为 0~100 的百分数并保留 2 位小数。</p>
 */
@Data
public class DashboardVO {

    private Filters filters;
    private Overview overview;
    private List<StatusCountItem> repairStatusDistribution = new ArrayList<>();
    private List<TrendPoint> repairTrend = new ArrayList<>();
    private List<CategoryCountItem> repairCategoryDistribution = new ArrayList<>();
    private List<StatusCountItem> appealStatusDistribution = new ArrayList<>();
    private List<TypeCountItem> appealTypeDistribution = new ArrayList<>();
    private List<TrendPoint> appealTrend = new ArrayList<>();
    private List<FeeCollectionPeriodItem> feeCollectionByPeriod = new ArrayList<>();
    private List<FeeStatusItem> feeStatusDistribution = new ArrayList<>();
    private List<FeeTypeItem> feeTypeDistribution = new ArrayList<>();
    private List<AnnouncementCommunityItem> announcementByCommunity = new ArrayList<>();
    private List<RepairCommunityItem> repairByCommunity = new ArrayList<>();
    private List<AppealCommunityItem> appealByCommunity = new ArrayList<>();
    private List<FeeCommunityItem> feeByCommunity = new ArrayList<>();

    /** 本次统计实际生效的查询条件（缺省日期已回填）。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Filters {
        private Long communityId;
        private LocalDate startDate;
        private LocalDate endDate;
    }

    /** 全局概览指标。 */
    @Data
    public static class Overview {
        private Long communityCount;
        private Long buildingCount;
        private Long roomCount;
        private Long ownerCount;

        private Long repairTotal;
        private Long repairOpen;
        private Long repairOverdue;
        private Long repairEvaluated;
        private BigDecimal avgEvaluationScore;

        private Long appealTotal;
        private Long appealOpen;
        private Long appealCompleted;
        private Long appealSuperviseTotal;

        private Long billTotal;
        private BigDecimal billAmountTotal;
        private BigDecimal billAmountPaid;
        private BigDecimal billAmountUnpaid;
        private BigDecimal collectionRate;
        private Long overdueBillCount;
        private BigDecimal overdueAmount;

        private Long announcementTotal;
        private Long announcementPublished;
        private Long announcementViewTotal;

        private BigDecimal fundDepositTotal;
        private BigDecimal fundExpenditureTotal;
        private BigDecimal fundBalance;
        private Boolean fundBalanced;
    }

    /** 报修/诉求状态分布条目（仅返回 count &gt; 0 的状态）。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StatusCountItem {
        private String status;
        private String label;
        private Long count;
    }

    /** 报修/诉求趋势点，覆盖日期范围内每一天。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TrendPoint {
        private LocalDate date;
        private Long created;
        private Long completed;
    }

    /** 报修分类分布条目。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CategoryCountItem {
        private String category;
        private Long count;
    }

    /** 诉求类型分布条目。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TypeCountItem {
        private String type;
        private String label;
        private Long count;
    }

    /** 按账期汇总的费用收缴情况。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FeeCollectionPeriodItem {
        private String period;
        private Long billCount;
        private BigDecimal totalAmount;
        private BigDecimal paidAmount;
        private BigDecimal unpaidAmount;
        private BigDecimal collectionRate;
    }

    /** 账单状态分布条目。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FeeStatusItem {
        private String status;
        private String label;
        private Long count;
        private BigDecimal amount;
    }

    /** 费用类型分布条目。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FeeTypeItem {
        private String feeType;
        private String label;
        private Long count;
        private BigDecimal amount;
    }

    /** 按小区统计的公告数据。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AnnouncementCommunityItem {
        private Long communityId;
        private String communityName;
        private Long total;
        private Long published;
        private Long viewCount;
    }

    /** 按小区统计的报修数据。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RepairCommunityItem {
        private Long communityId;
        private String communityName;
        private Long total;
        private Long open;
        private Long overdue;
        private Long evaluated;
    }

    /** 按小区统计的诉求数据。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AppealCommunityItem {
        private Long communityId;
        private String communityName;
        private Long total;
        private Long open;
        private Long completed;
    }

    /** 按小区统计的费用数据。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FeeCommunityItem {
        private Long communityId;
        private String communityName;
        private Long billCount;
        private BigDecimal totalAmount;
        private BigDecimal paidAmount;
        private BigDecimal unpaidAmount;
        private BigDecimal collectionRate;
        private Long overdueCount;
    }
}
