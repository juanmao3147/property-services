<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="系统管理"
    title="操作日志"
    description="查询系统关键操作审计记录，追溯操作人、操作对象与执行结果（仅管理员可访问）。"
    :features="[
      '审计日志分页列表，支持关键词 / 操作动作 / 资源类型 / 结果 / 时间范围筛选',
      '操作详情与请求参数（已脱敏）查看',
      '操作动作下拉选项（/api/admin/audit-logs/actions）',
      '路由守卫限制：仅 ADMIN 可访问，STAFF 访问将跳转 /403',
    ]"
  />
</template>
