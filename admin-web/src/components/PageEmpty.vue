<script setup lang="ts">
withDefaults(
  defineProps<{
    description?: string
    hint?: string
    imageSize?: number
  }>(),
  { description: '暂无数据', imageSize: 96 },
)
</script>

<template>
  <div class="page-empty">
    <el-empty :description="description" :image-size="imageSize" />
    <p v-if="hint" class="page-empty__hint">{{ hint }}</p>
    <div v-if="$slots.default" class="page-empty__actions">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.page-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 100%;
  padding: 20px 12px;
}

.page-empty :deep(.el-empty) {
  padding: 8px 0;
}

.page-empty :deep(.el-empty__description p) {
  margin-top: 4px;
  color: var(--c-text-secondary);
  font-size: 13px;
}

.page-empty__hint {
  max-width: 360px;
  margin: 2px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.7;
  text-align: center;
}

.page-empty__actions {
  margin-top: 12px;
}
</style>
