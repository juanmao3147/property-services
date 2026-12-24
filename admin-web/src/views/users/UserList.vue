<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="基础信息"
    title="住户与账号"
    description="统一管理业主、物业人员与管理员账号及角色授权；物业人员仅可查看列表与选项。"
    :features="[
      '用户分页列表，支持关键词 / 角色 / 小区 / 状态筛选',
      '新增、编辑用户与角色分配（仅 ADMIN）',
      '重置用户密码（仅 ADMIN）',
      '物业人员仅可读：列表与下拉选项查询',
    ]"
  />
</template>
