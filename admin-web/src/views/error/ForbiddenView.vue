<script setup lang="ts">
import ErrorPage from '@/components/ErrorPage.vue'
</script>

<template>
  <ErrorPage
    code="403"
    title="无权限访问该页面"
    description="当前账号没有访问此页面的权限。"
    hint="操作日志等系统管理功能仅对系统管理员（ADMIN）开放。如需访问，请联系系统管理员或切换为管理员账号后重试。"
  />
</template>
