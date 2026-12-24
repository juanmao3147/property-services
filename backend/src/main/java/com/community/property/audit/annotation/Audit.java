package com.community.property.audit.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注在 Controller 的写操作方法上，由 AuditAspect 自动记录关键业务操作日志。
 * 示例：@Audit(action = "发布公告", resourceType = "小区公告", summary = "发布小区公告")
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audit {

    /** 操作动作（中文短标签，用于审计列表展示与筛选），如“受理报修工单”。 */
    String action();

    /** 资源类型，如“报修工单”“费用账单”。 */
    String resourceType() default "";

    /** 摘要；为空时使用 action。 */
    String summary() default "";
}
