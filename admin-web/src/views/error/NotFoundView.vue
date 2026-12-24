<script setup lang="ts">
import ErrorPage from '@/components/ErrorPage.vue'
</script>

<template>
  <ErrorPage
    code="404"
    title="页面走丢了"
    description="您访问的页面不存在或已被移动。"
    hint="请检查链接地址是否正确；也可以返回数据看板，继续查看社区服务运行情况。"
  />
</template>
