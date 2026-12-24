package com.community.property.billing;

import com.community.property.billing.service.BillingScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 测试 profile 下 app.scheduling.enabled=false：调度器 Bean 不注册（不会在启动时自动补账单/扫描）。
 */
@Transactional
class BillingSchedulingIntegrationTest extends BillingTestSupport {

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void schedulerBeanIsNotRegisteredWhenSchedulingDisabledInTestProfile() {
        assertThat(applicationContext.getBeanNamesForType(BillingScheduler.class)).isEmpty();
        assertThat(applicationContext.containsBean("billingScheduler")).isFalse();
    }
}
