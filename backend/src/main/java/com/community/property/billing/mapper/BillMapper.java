package com.community.property.billing.mapper;

import com.community.property.billing.dto.BillCandidate;
import com.community.property.billing.dto.BillQuery;
import com.community.property.billing.dto.BillVO;
import com.community.property.billing.entity.Bill;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface BillMapper {

    List<BillVO> selectPage(@Param("q") BillQuery query);

    long countPage(@Param("q") BillQuery query);

    BillVO selectVoById(@Param("id") Long id);

    Bill selectById(@Param("id") Long id);

    /**
     * 条件更新：仅 UNPAID / OVERDUE 可置为 PAID，返回受影响行数（并发下只有一个事务成功）。
     */
    int markPaid(@Param("id") Long id, @Param("paidAt") LocalDateTime paidAt);

    List<BillCandidate> selectPropertyCandidates(@Param("period") String period, @Param("communityId") Long communityId);

    List<BillCandidate> selectParkingCandidates(@Param("period") String period, @Param("communityId") Long communityId);

    /**
     * 幂等插入：source_key / bill_no 唯一键冲突时忽略，返回 1=插入成功、0=已存在。
     */
    int insertIgnore(Bill bill);

    List<Bill> selectOverdueUnpaid();

    /**
     * 条件更新：仅当仍为 UNPAID 且已到期时置为 OVERDUE。
     */
    int markOverdue(@Param("id") Long id);
}
