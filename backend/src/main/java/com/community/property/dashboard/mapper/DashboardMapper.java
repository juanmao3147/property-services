package com.community.property.dashboard.mapper;

import com.community.property.dashboard.dto.DashboardRows;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 统计看板聚合查询。所有方法均为只读聚合，按固定次数查询，不随数据量产生 N+1。
 *
 * <p>时间参数约定：{@code startTime} 含，{@code endTimeExclusive} 不含（即 endDate + 1 天 00:00）；
 * {@code startPeriod}/{@code endPeriod} 为 yyyy-MM 账期（含首尾）。</p>
 */
@Mapper
public interface DashboardMapper {

    /** 统计范围内的小区（communityId 为空表示全部），按 id 升序。 */
    List<DashboardRows.Community> selectCommunities(@Param("communityId") Long communityId);

    long countBuildings(@Param("communityId") Long communityId);

    long countRooms(@Param("communityId") Long communityId);

    /** 业主数：启用状态且拥有 OWNER 角色的用户数。 */
    long countOwners(@Param("communityId") Long communityId);

    DashboardRows.RepairOverview selectRepairOverview(@Param("communityId") Long communityId,
                                                      @Param("startTime") LocalDateTime startTime,
                                                      @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    DashboardRows.AppealOverview selectAppealOverview(@Param("communityId") Long communityId,
                                                      @Param("startTime") LocalDateTime startTime,
                                                      @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    DashboardRows.BillOverview selectBillOverview(@Param("communityId") Long communityId,
                                                  @Param("startPeriod") String startPeriod,
                                                  @Param("endPeriod") String endPeriod);

    DashboardRows.AnnouncementOverview selectAnnouncementOverview(@Param("communityId") Long communityId,
                                                                  @Param("startTime") LocalDateTime startTime,
                                                                  @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    /** 大修基金汇总：缴存合计、支出合计取流水，余额取楼栋台账；不受日期影响。 */
    DashboardRows.FundOverview selectFundOverview(@Param("communityId") Long communityId);

    List<DashboardRows.StatusCount> selectRepairStatusDistribution(@Param("communityId") Long communityId,
                                                                   @Param("startTime") LocalDateTime startTime,
                                                                   @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.CategoryCount> selectRepairCategoryDistribution(@Param("communityId") Long communityId,
                                                                       @Param("startTime") LocalDateTime startTime,
                                                                       @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.DateCount> selectRepairCreatedByDate(@Param("communityId") Long communityId,
                                                            @Param("startTime") LocalDateTime startTime,
                                                            @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.DateCount> selectRepairCompletedByDate(@Param("communityId") Long communityId,
                                                              @Param("startTime") LocalDateTime startTime,
                                                              @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.StatusCount> selectAppealStatusDistribution(@Param("communityId") Long communityId,
                                                                   @Param("startTime") LocalDateTime startTime,
                                                                   @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.TypeCount> selectAppealTypeDistribution(@Param("communityId") Long communityId,
                                                               @Param("startTime") LocalDateTime startTime,
                                                               @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.DateCount> selectAppealCreatedByDate(@Param("communityId") Long communityId,
                                                            @Param("startTime") LocalDateTime startTime,
                                                            @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.DateCount> selectAppealCompletedByDate(@Param("communityId") Long communityId,
                                                              @Param("startTime") LocalDateTime startTime,
                                                              @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.FeePeriod> selectFeeCollectionByPeriod(@Param("communityId") Long communityId,
                                                              @Param("startPeriod") String startPeriod,
                                                              @Param("endPeriod") String endPeriod);

    List<DashboardRows.FeeStatus> selectFeeStatusDistribution(@Param("communityId") Long communityId,
                                                              @Param("startPeriod") String startPeriod,
                                                              @Param("endPeriod") String endPeriod);

    List<DashboardRows.FeeType> selectFeeTypeDistribution(@Param("communityId") Long communityId,
                                                          @Param("startPeriod") String startPeriod,
                                                          @Param("endPeriod") String endPeriod);

    List<DashboardRows.AnnouncementCommunity> selectAnnouncementByCommunity(@Param("communityId") Long communityId,
                                                                            @Param("startTime") LocalDateTime startTime,
                                                                            @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.RepairCommunity> selectRepairByCommunity(@Param("communityId") Long communityId,
                                                                @Param("startTime") LocalDateTime startTime,
                                                                @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.AppealCommunity> selectAppealByCommunity(@Param("communityId") Long communityId,
                                                                @Param("startTime") LocalDateTime startTime,
                                                                @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    List<DashboardRows.FeeCommunity> selectFeeByCommunity(@Param("communityId") Long communityId,
                                                          @Param("startPeriod") String startPeriod,
                                                          @Param("endPeriod") String endPeriod);
}
