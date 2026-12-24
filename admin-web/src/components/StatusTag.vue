<script setup lang="ts">
import { computed } from 'vue'
import { getStatusMeta, type StatusTagType } from '@/utils/labels'

/**
 * 统一状态标签：`<StatusTag type="repairStatus" :value="row.status" />`
 * - `type` 对应 src/utils/labels.ts 的 STATUS_META_REGISTRY
 * - 未知枚举值降级为 fallback（默认显示原值 / `—`），不会报错
 * - 颜色 / 中文文案统一来自 labels.ts，业务页面请勿各自硬编码
 */
const props = withDefaults(
  defineProps<{
    type: StatusTagType
    value: string | number | null | undefined
    /** 未知值时的兜底文案；不传时显示原值（空值显示 —） */
    fallback?: string
    size?: 'small' | 'default' | 'large'
    effect?: 'light' | 'dark' | 'plain'
    showDot?: boolean
  }>(),
  { size: 'small', effect: 'light', showDot: true },
)

const meta = computed(() => getStatusMeta(props.type, props.value))
const fallbackText = computed(() => {
  if (props.fallback !== undefined) return props.fallback
  if (props.value === null || props.value === undefined || props.value === '') return '—'
  return String(props.value)
})
</script>

<template>
  <el-tag
    v-if="meta"
    class="status-tag"
    :type="meta.type"
    :size="size"
    :effect="effect"
    round
    disable-transitions
  >
    <span
      v-if="showDot"
      class="status-tag__dot"
      :style="{ backgroundColor: meta.color }"
      aria-hidden="true"
    />
    {{ meta.label }}
  </el-tag>
  <span v-else class="status-tag__unknown">{{ fallbackText }}</span>
</template>

<style scoped>
.status-tag {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-weight: 500;
  letter-spacing: 0.01em;
}

.status-tag__dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  flex: none;
}

.status-tag__unknown {
  color: var(--c-text-muted);
  font-size: 13px;
}
</style>
