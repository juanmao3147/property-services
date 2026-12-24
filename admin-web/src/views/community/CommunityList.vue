<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="基础信息"
    title="小区管理"
    description="维护小区基础档案与物业服务信息；仅管理员可新增、编辑与删除，物业人员只读。"
    :features="[
      '小区档案列表（地址、物业公司、服务电话、楼栋 / 房屋统计）',
      '新增、编辑、删除小区（仅 ADMIN；STAFF 只读）',
      '删除前校验是否存在楼栋（409 提示）',
      '写操作自动记入操作日志',
    ]"
  />
</template>
