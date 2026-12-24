package com.community.property.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 月度账单生成结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BillGenerateResult {

    private String period;
    private int created;
    private int skipped;
    private BigDecimal totalAmount;
}
