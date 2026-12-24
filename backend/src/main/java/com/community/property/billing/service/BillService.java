package com.community.property.billing.service;

import com.community.property.billing.constant.BillingConstants;
import com.community.property.billing.dto.BillCandidate;
import com.community.property.billing.dto.BillGenerateRequest;
import com.community.property.billing.dto.BillGenerateResult;
import com.community.property.billing.dto.BillQuery;
import com.community.property.billing.dto.BillVO;
import com.community.property.billing.dto.OverdueResult;
import com.community.property.billing.dto.PayRequest;
import com.community.property.billing.dto.PaymentVO;
import com.community.property.billing.entity.Bill;
import com.community.property.billing.entity.Payment;
import com.community.property.billing.mapper.BillMapper;
import com.community.property.billing.mapper.BillingRefMapper;
import com.community.property.billing.mapper.PaymentMapper;
import com.community.property.billing.support.BillingHelper;
import com.community.property.common.api.PageResult;
import com.community.property.common.constant.LabelMaps;
import com.community.property.common.constant.NotificationTypes;
import com.community.property.common.exception.BusinessException;
import com.community.property.notification.service.NotificationService;
import com.community.property.security.LoginUser;
import com.community.property.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 账单查询、缴费登记、月度账单幂等生成与逾期标记。
 */
@Service
@RequiredArgsConstructor
public class BillService {

    private final BillMapper billMapper;
    private final PaymentMapper paymentMapper;
    private final BillingRefMapper billingRefMapper;
    private final NotificationService notificationService;

    // ---------- 查询 ----------

    @Transactional(readOnly = true)
    public PageResult<BillVO> page(BillQuery query) {
        normalizeBillQuery(query);
        if (!BillingHelper.isStaffOrAdmin()) {
            // 业主强制仅本人：忽略前端传入的 ownerUserId
            query.setOwnerUserId(SecurityUtils.currentUserId());
        }
        List<BillVO> list = billMapper.selectPage(query);
        list.forEach(this::enrichBill);
        long total = billMapper.countPage(query);
        return PageResult.of(list, total, query.getSafePage(), query.getSafeSize());
    }

    @Transactional(readOnly = true)
    public BillVO detail(Long id) {
        BillVO vo = billMapper.selectVoById(id);
        if (vo == null) {
            throw BusinessException.notFound("账单不存在");
        }
        if (!BillingHelper.isStaffOrAdmin() && !SecurityUtils.currentUserId().equals(vo.getOwnerUserId())) {
            throw BusinessException.forbidden("无权查看该账单");
        }
        enrichBill(vo);
        return vo;
    }

    // ---------- 缴费登记 ----------

    @Transactional(rollbackFor = Exception.class)
    public PaymentVO pay(Long billId, PayRequest request) {
        LoginUser current = SecurityUtils.currentUser();
        Bill bill = billMapper.selectById(billId);
        if (bill == null) {
            throw BusinessException.notFound("账单不存在");
        }
        boolean staff = current.hasAnyRole("STAFF", "ADMIN");
        if (!staff && !current.getId().equals(bill.getOwnerUserId())) {
            throw BusinessException.forbidden("无权缴纳该账单");
        }
        String payMethod = request.getPayMethod() == null ? null : request.getPayMethod().trim();
        if (payMethod == null || !BillingConstants.PAY_METHODS.contains(payMethod)) {
            throw BusinessException.badRequest("缴费方式只能是 WECHAT、ALIPAY 或 BANK");
        }
        if (BillingConstants.BILL_PAID.equals(bill.getStatus())) {
            throw BusinessException.conflict("该账单已缴清，请勿重复缴费");
        }
        if (!BillingConstants.BILL_UNPAID.equals(bill.getStatus())
                && !BillingConstants.BILL_OVERDUE.equals(bill.getStatus())) {
            throw BusinessException.conflict("当前账单状态不可缴费");
        }

        LocalDateTime now = LocalDateTime.now(BillingConstants.BILLING_ZONE);
        // 条件 UPDATE 保证并发下同一账单只有一个事务能成功
        int updated = billMapper.markPaid(billId, now);
        if (updated == 0) {
            throw BusinessException.conflict("该账单已缴清，请勿重复缴费");
        }
        Payment payment = Payment.builder()
                .paymentNo(buildPaymentNo(bill.getBillNo()))
                .billId(billId)
                .ownerUserId(bill.getOwnerUserId())
                .amount(bill.getAmount().setScale(2, RoundingMode.HALF_UP))
                .payMethod(payMethod)
                .status(BillingConstants.PAYMENT_SUCCESS)
                .paidAt(now)
                .remark(BillingHelper.trimToNull(request.getRemark()))
                .createdAt(now)
                .build();
        try {
            paymentMapper.insert(payment);
        } catch (DuplicateKeyException e) {
            // 唯一键 uk_payments_bill 兜底：并发重复缴费
            throw BusinessException.conflict("该账单已缴清，请勿重复缴费");
        }

        PaymentVO vo = paymentMapper.selectVoById(payment.getId());
        if (vo == null) {
            throw new BusinessException(500, "缴费记录生成失败");
        }
        enrichPayment(vo);

        String feeTypeLabel = LabelMaps.label(LabelMaps.FEE_TYPE, bill.getFeeType());
        String payMethodLabel = LabelMaps.label(LabelMaps.PAY_METHOD, payMethod);
        String content = "您已成功缴纳 " + bill.getPeriod() + " " + feeTypeLabel + "账单，金额 "
                + bill.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString()
                + " 元，缴费方式：" + payMethodLabel + "。";
        notificationService.sendToUser(bill.getOwnerUserId(), NotificationTypes.BILL,
                BillingConstants.TITLE_PAYMENT_SUCCESS, content, NotificationTypes.BILL, billId,
                BillingConstants.BILL_DETAIL_LINK_PREFIX + billId);
        return vo;
    }

    // ---------- 月度账单生成 ----------

    @Transactional(rollbackFor = Exception.class)
    public BillGenerateResult generate(BillGenerateRequest request) {
        YearMonth yearMonth = BillingHelper.parsePeriod(request.getPeriod());
        YearMonth currentMonth = YearMonth.now(BillingConstants.BILLING_ZONE);
        if (yearMonth.isAfter(currentMonth)) {
            throw BusinessException.badRequest("账期不能晚于当前月份");
        }
        String period = yearMonth.toString();

        Long communityId = request.getCommunityId();
        if (communityId != null && billingRefMapper.selectCommunityName(communityId) == null) {
            throw BusinessException.badRequest("小区不存在");
        }

        LocalDate dueDate = yearMonth.atEndOfMonth();
        LocalDateTime now = LocalDateTime.now(BillingConstants.BILLING_ZONE);
        List<BillCandidate> candidates = new ArrayList<>();
        candidates.addAll(billMapper.selectPropertyCandidates(period, communityId));
        candidates.addAll(billMapper.selectParkingCandidates(period, communityId));

        int created = 0;
        int skipped = 0;
        BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        Map<Long, OwnerAggregate> aggregates = new LinkedHashMap<>();

        for (BillCandidate candidate : candidates) {
            if (Boolean.TRUE.equals(candidate.getAlreadyExists())) {
                skipped++;
                continue;
            }
            BigDecimal amount = candidate.getAmount() == null
                    ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                    : candidate.getAmount().setScale(2, RoundingMode.HALF_UP);
            Bill bill = Bill.builder()
                    .billNo(candidate.getBillNo())
                    .communityId(candidate.getCommunityId())
                    .ownerUserId(candidate.getOwnerUserId())
                    .roomId(candidate.getRoomId())
                    .parkingSpaceId(candidate.getParkingSpaceId())
                    .feeType(candidate.getFeeType())
                    .period(period)
                    .amount(amount)
                    .dueDate(dueDate)
                    .status(BillingConstants.BILL_UNPAID)
                    .description(candidate.getDescription())
                    .sourceKey(candidate.getSourceKey())
                    .generatedAt(now)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            // 唯一键（source_key / bill_no）保证幂等；并发下只有一个事务插入成功
            int inserted = billMapper.insertIgnore(bill);
            if (inserted > 0) {
                created++;
                totalAmount = totalAmount.add(amount);
                OwnerAggregate aggregate = aggregates.computeIfAbsent(candidate.getOwnerUserId(),
                        key -> new OwnerAggregate());
                aggregate.add(amount);
            } else {
                skipped++;
            }
        }

        // 每个有新账单的业主仅发送一条聚合通知；重复生成（无新增）不发送
        for (Map.Entry<Long, OwnerAggregate> entry : aggregates.entrySet()) {
            OwnerAggregate aggregate = entry.getValue();
            String content = "您本期共有 " + aggregate.count + " 张账单待查看，合计金额 "
                    + aggregate.amount.toPlainString() + " 元，请及时通过费用中心缴纳。";
            notificationService.sendToUser(entry.getKey(), NotificationTypes.BILL,
                    BillingConstants.TITLE_BILL_GENERATED, content, NotificationTypes.BILL, 0L,
                    BillingConstants.BILL_LIST_LINK);
        }

        return BillGenerateResult.builder()
                .period(period)
                .created(created)
                .skipped(skipped)
                .totalAmount(totalAmount)
                .build();
    }

    // ---------- 逾期标记 ----------

    @Transactional(rollbackFor = Exception.class)
    public OverdueResult markOverdue() {
        List<Bill> candidates = billMapper.selectOverdueUnpaid();
        int affected = 0;
        Map<Long, OwnerAggregate> aggregates = new LinkedHashMap<>();
        for (Bill bill : candidates) {
            int updated = billMapper.markOverdue(bill.getId());
            if (updated > 0) {
                affected++;
                BigDecimal amount = bill.getAmount() == null
                        ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                        : bill.getAmount().setScale(2, RoundingMode.HALF_UP);
                OwnerAggregate aggregate = aggregates.computeIfAbsent(bill.getOwnerUserId(),
                        key -> new OwnerAggregate());
                aggregate.add(amount);
            }
        }
        for (Map.Entry<Long, OwnerAggregate> entry : aggregates.entrySet()) {
            OwnerAggregate aggregate = entry.getValue();
            String content = "您有 " + aggregate.count + " 张账单已逾期，合计金额 "
                    + aggregate.amount.toPlainString()
                    + " 元，请尽快通过费用中心补缴，以免影响服务。";
            notificationService.sendToUser(entry.getKey(), NotificationTypes.BILL,
                    BillingConstants.TITLE_BILL_OVERDUE, content, NotificationTypes.BILL, 0L,
                    BillingConstants.BILL_LIST_LINK);
        }
        return OverdueResult.builder().affected(affected).build();
    }

    // ---------- 内部辅助 ----------

    private void normalizeBillQuery(BillQuery query) {
        query.setKeyword(BillingHelper.trimToNull(query.getKeyword()));
        query.setFeeType(BillingHelper.normalizeFeeTypeFilter(query.getFeeType()));
        query.setPeriod(BillingHelper.normalizePeriodFilter(query.getPeriod()));
        String status = BillingHelper.trimToNull(query.getStatus());
        if (status != null && !BillingConstants.BILL_STATUSES.contains(status)) {
            throw BusinessException.badRequest("账单状态只能是 UNPAID、PAID 或 OVERDUE");
        }
        query.setStatus(status);
    }

    private void enrichBill(BillVO vo) {
        vo.setFeeTypeLabel(LabelMaps.label(LabelMaps.FEE_TYPE, vo.getFeeType()));
        vo.setStatusLabel(LabelMaps.label(LabelMaps.BILL_STATUS, vo.getStatus()));
        PaymentVO payment = vo.getPayment();
        if (payment != null) {
            payment.setBillNo(vo.getBillNo());
            payment.setCommunityId(vo.getCommunityId());
            payment.setCommunityName(vo.getCommunityName());
            payment.setOwnerUserId(vo.getOwnerUserId());
            payment.setOwnerName(vo.getOwnerName());
            payment.setFeeType(vo.getFeeType());
            payment.setFeeTypeLabel(vo.getFeeTypeLabel());
            payment.setPeriod(vo.getPeriod());
            payment.setPayMethodLabel(LabelMaps.label(LabelMaps.PAY_METHOD, payment.getPayMethod()));
        }
    }

    private void enrichPayment(PaymentVO vo) {
        vo.setFeeTypeLabel(LabelMaps.label(LabelMaps.FEE_TYPE, vo.getFeeType()));
        vo.setPayMethodLabel(LabelMaps.label(LabelMaps.PAY_METHOD, vo.getPayMethod()));
    }

    /**
     * 缴费单号：PAY + 账单号去掉 BL 前缀（与种子数据一致，bill_no 唯一保证 payment_no 唯一）。
     */
    private String buildPaymentNo(String billNo) {
        String base = billNo != null && billNo.startsWith("BL") ? billNo.substring(2) : billNo;
        String paymentNo = "PAY" + base;
        return paymentNo.length() <= 40 ? paymentNo : paymentNo.substring(0, 40);
    }

    private static final class OwnerAggregate {
        private int count;
        private BigDecimal amount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        private void add(BigDecimal value) {
            count++;
            amount = amount.add(value.setScale(2, RoundingMode.HALF_UP));
        }
    }
}
