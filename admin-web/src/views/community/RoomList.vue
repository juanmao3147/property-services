<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="基础信息"
    title="房屋管理"
    description="管理房屋档案、业主绑定与入住状态，支撑报修、诉求与账单归属。"
    :features="[
      '房屋分页列表，支持小区 / 楼栋 / 入住状态 / 关键词筛选',
      '新增、编辑、删除房屋，维护面积与入住状态',
      '绑定业主（仅启用用户可选）与房号唯一性校验',
      '写操作自动记入操作日志',
    ]"
  />
</template>
