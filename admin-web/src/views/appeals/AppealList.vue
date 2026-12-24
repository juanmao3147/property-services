<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="物业业务"
    title="诉求投诉"
    description="受理业主诉求与投诉，跟踪处理反馈、办结与督办全过程。"
    :features="[
      '诉求 / 投诉分页列表，支持类型 / 分类 / 状态 / 关键词筛选',
      '受理、开始处理、反馈结果与办结（STAFF / ADMIN）',
      '诉求详情、处理时间线与督办记录',
      '督办次数与未办结提醒',
    ]"
  />
</template>
