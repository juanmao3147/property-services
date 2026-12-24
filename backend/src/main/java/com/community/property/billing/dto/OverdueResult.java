package com.community.property.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 逾期标记结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OverdueResult {

    private int affected;
}
