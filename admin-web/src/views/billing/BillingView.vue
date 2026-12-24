<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="物业业务"
    title="费用管理"
    description="管理收费标准、停车位、月度账单生成、缴费登记与缴费记录。"
    :features="[
      '账单列表与缴费记录，支持小区 / 费用类型 / 账期 / 状态筛选',
      '生成月度账单、标记逾期、缴费登记（STAFF / ADMIN）',
      '收费标准与停车位维护',
      '账单详情与缴费信息查看',
    ]"
  />
</template>
