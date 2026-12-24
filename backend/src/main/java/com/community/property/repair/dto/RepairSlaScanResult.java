package com.community.property.repair.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RepairSlaScanResult {

    private int reminded;
    private int escalated;
    private LocalDateTime scannedAt;
}
