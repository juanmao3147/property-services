<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="社区资讯"
    title="公告通知"
    description="发布与管理小区公告、装修通知，跟踪发布状态与阅读触达。"
    :features="[
      '公告分页列表，支持小区 / 分类 / 状态 / 关键词筛选',
      '新建、编辑、置顶、发布与删除公告（STAFF / ADMIN）',
      '公告详情、正文预览与浏览量展示',
      '发布公告后自动向小区业主发送站内通知',
    ]"
  />
</template>
