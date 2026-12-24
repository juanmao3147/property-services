package com.community.property.dashboard.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 看板聚合 SQL 的中间投影（仅 Mapper 与 Service 内部使用，不直接暴露给前端）。
 *
 * <p>所有原始合计值保持数据库 DECIMAL 精度（BigDecimal）；派生值（open、unpaid、
 * collectionRate、balanced 等）由 Service 统一计算，保证各处口径一致。</p>
 */
public final class DashboardRows {

    private DashboardRows() {
    }

    /** 小区范围引用。 */
    @Data
    public static class Community {
        private Long id;
        private String name;
    }

    @Data
    public static class RepairOverview {
        private Long total;
        private Long evaluated;
        private Long overdue;
        private BigDecimal avgEvaluationScore;
    }

    @Data
    public static class AppealOverview {
        private Long total;
        private Long completed;
        private Long superviseTotal;
    }

    @Data
    public static class BillOverview {
        private Long total;
        private BigDecimal amountTotal;
        private BigDecimal amountPaid;
        private Long overdueCount;
        private BigDecimal overdueAmount;
    }

    @Data
    public static class AnnouncementOverview {
        private Long total;
        private Long published;
        private Long viewTotal;
    }

    @Data
    public static class FundOverview {
        private BigDecimal depositTotal;
        private BigDecimal expenditureTotal;
        private BigDecimal balance;
    }

    @Data
    public static class StatusCount {
        private String status;
        private Long count;
    }

    @Data
    public static class CategoryCount {
        private String category;
        private Long count;
    }

    @Data
    public static class TypeCount {
        private String type;
        private Long count;
    }

    @Data
    public static class DateCount {
        private LocalDate date;
        private Long count;
    }

    @Data
    public static class FeePeriod {
        private String period;
        private Long billCount;
        private BigDecimal totalAmount;
        private BigDecimal paidAmount;
    }

    @Data
    public static class FeeStatus {
        private String status;
        private Long count;
        private BigDecimal amount;
    }

    @Data
    public static class FeeType {
        private String feeType;
        private Long count;
        private BigDecimal amount;
    }

    @Data
    public static class AnnouncementCommunity {
        private Long communityId;
        private String communityName;
        private Long total;
        private Long published;
        private Long viewCount;
    }

    @Data
    public static class RepairCommunity {
        private Long communityId;
        private String communityName;
        private Long total;
        private Long evaluated;
        private Long overdue;
    }

    @Data
    public static class AppealCommunity {
        private Long communityId;
        private String communityName;
        private Long total;
        private Long completed;
    }

    @Data
    public static class FeeCommunity {
        private Long communityId;
        private String communityName;
        private Long billCount;
        private BigDecimal totalAmount;
        private BigDecimal paidAmount;
        private Long overdueCount;
    }
}
