<script setup lang="ts">
import PagePlaceholder from '@/components/PagePlaceholder.vue'
</script>

<template>
  <PagePlaceholder
    eyebrow="基础信息"
    title="楼栋管理"
    description="维护各小区楼栋档案，为房屋、报修与诉求提供基础归属。"
    :features="[
      '按小区筛选楼栋列表，展示楼层数、总户数与房屋数量',
      '新增、编辑、删除楼栋（STAFF / ADMIN）',
      '同小区内楼栋编码 / 名称唯一性校验提示',
      '存在房屋的楼栋禁止删除（409 提示）',
    ]"
  />
</template>
