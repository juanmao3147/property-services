<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="物业业务"
    title="大修基金"
    description="分楼栋管理大修基金缴存与支出，实时核对账目平衡并公示。"
    :features="[
      '基金汇总、楼栋余额台账与平衡校验徽标',
      '缴存 / 支出流水查询与登记（STAFF / ADMIN）',
      '新增支出余额不足拦截（409 提示）',
      '账目复核与公示口径核对（缴存 − 支出 = 余额）',
    ]"
  />
</template>
