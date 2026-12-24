<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="物业业务"
    title="报修工单"
    description="跟踪报修工单从受理、派工、维修到业主确认评价的全流程。"
    :features="[
      '工单分页列表，支持状态 / 紧急度 / 超时 / 关键词筛选',
      '接单派工、开始维修、提交完工（STAFF / ADMIN）',
      '工单详情、服务时间线与 SLA 超时升级',
      '业主确认、评价与退回重办记录查看',
    ]"
  />
</template>
