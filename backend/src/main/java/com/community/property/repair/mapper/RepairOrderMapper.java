package com.community.property.repair.mapper;

import com.community.property.repair.dto.RepairQuery;
import com.community.property.repair.entity.RepairOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface RepairOrderMapper {

    int insert(RepairOrder order);

    RepairOrder findById(@Param("id") Long id);

    List<RepairOrder> selectPage(@Param("q") RepairQuery query, @Param("now") LocalDateTime now);

    long countPage(@Param("q") RepairQuery query, @Param("now") LocalDateTime now);

    /** 当日最大流水号（仅统计纯数字后缀，如 RP20261225-0009）。 */
    long selectMaxDailySequence(@Param("prefix") String prefix);

    int accept(@Param("id") Long id,
               @Param("acceptorId") Long acceptorId,
               @Param("acceptorName") String acceptorName,
               @Param("workerName") String workerName,
               @Param("acceptedAt") LocalDateTime acceptedAt,
               @Param("processDeadline") LocalDateTime processDeadline);

    int start(@Param("id") Long id,
              @Param("now") LocalDateTime now,
              @Param("processDeadline") LocalDateTime processDeadline,
              @Param("resetProcessDeadline") boolean resetProcessDeadline);

    int complete(@Param("id") Long id,
                 @Param("repairResult") String repairResult,
                 @Param("completeImages") String completeImages,
                 @Param("completedAt") LocalDateTime completedAt);

    int confirm(@Param("id") Long id, @Param("confirmedAt") LocalDateTime confirmedAt);

    int evaluate(@Param("id") Long id,
                 @Param("score") Integer score,
                 @Param("comment") String comment,
                 @Param("evaluatedAt") LocalDateTime evaluatedAt);

    int reject(@Param("id") Long id,
               @Param("reason") String reason,
               @Param("now") LocalDateTime now,
               @Param("processDeadline") LocalDateTime processDeadline);

    int escalateManually(@Param("id") Long id, @Param("escalatedAt") LocalDateTime escalatedAt);

    List<RepairOrder> findReminderCandidates(@Param("now") LocalDateTime now);

    List<RepairOrder> findEscalationCandidates(@Param("threshold") LocalDateTime threshold);

    /** 原子占用一次提醒资格：仅当 reminder_count=0 且仍超时时 +1。 */
    int claimReminder(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** 原子占用自动升级资格：仅当未升级且仍超时超过阈值时置为已升级。 */
    int claimEscalation(@Param("id") Long id,
                        @Param("threshold") LocalDateTime threshold,
                        @Param("now") LocalDateTime now);

    List<String> findRoleCodesByUserId(@Param("userId") Long userId);

    Long findUserCommunityId(@Param("userId") Long userId);
}
