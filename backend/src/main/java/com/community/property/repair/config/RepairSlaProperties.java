package com.community.property.repair.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 报修 SLA 配置，对应 application.yml 中的 app.repair.*。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.repair")
public class RepairSlaProperties {

    /** 提交后必须接单的时限（分钟）。 */
    private long acceptSlaMinutes = 120L;

    /** 接单/返工后必须完成维修的时限（分钟）。 */
    private long handleSlaMinutes = 720L;

    /** 超过期限多少分钟仍未处理则自动升级。 */
    private long escalateAfterMinutes = 60L;

    /** 自动扫描固定延迟（毫秒）。 */
    private long scanFixedDelayMs = 60000L;

    /** 启动后首次扫描的延迟（毫秒）。 */
    private long scanInitialDelayMs = 15000L;
}
