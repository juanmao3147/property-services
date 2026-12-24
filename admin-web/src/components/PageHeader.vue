<script setup lang="ts">
withDefaults(
  defineProps<{
    /** 页面主标题（与路由 meta.title、顶栏面包屑保持一致） */
    title: string
    /** 页面说明文案 */
    description?: string
    /** 标题上方的小引题（默认取菜单分组） */
    eyebrow?: string
  }>(),
  {},
)
</script>

<template>
  <header class="page-header">
    <div class="page-header__copy">
      <p v-if="eyebrow" class="page-header__eyebrow">
        <span class="page-header__eyebrow-dot" aria-hidden="true"></span>
        {{ eyebrow }}
      </p>
      <h1 class="page-header__title">{{ title }}</h1>
      <p v-if="description" class="page-header__description">{{ description }}</p>
    </div>
    <div v-if="$slots.actions" class="page-header__actions">
      <slot name="actions" />
    </div>
  </header>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 22px;
}

.page-header__copy {
  min-width: 0;
}

.page-header__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 10px;
  color: var(--c-brand-600);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.12em;
}

.page-header__eyebrow-dot {
  width: 16px;
  height: 2px;
  border-radius: 999px;
  background: linear-gradient(90deg, var(--c-brand-500), var(--c-brand-300));
}

.page-header__title {
  margin: 0;
  color: var(--c-text);
  font-size: clamp(24px, 2.2vw, 30px);
  font-weight: 700;
  letter-spacing: -0.02em;
  line-height: 1.25;
}

.page-header__description {
  max-width: 680px;
  margin: 10px 0 0;
  color: var(--c-text-secondary);
  font-size: 14px;
  line-height: 1.7;
}

.page-header__actions {
  display: flex;
  flex: none;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding-bottom: 2px;
}

@media (max-width: 720px) {
  .page-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }

  .page-header__actions {
    width: 100%;
  }
}
</style>
