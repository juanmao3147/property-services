<script setup lang="ts">
withDefaults(
  defineProps<{
    title: string
    subtitle?: string
    tone?: 'green' | 'teal' | 'amber' | 'rose' | 'slate'
  }>(),
  { tone: 'green' },
)
</script>

<template>
  <article class="chart-panel" :class="`chart-panel--${tone}`">
    <header class="chart-panel__head">
      <div class="chart-panel__titles">
        <h3 class="chart-panel__title">
          <span class="chart-panel__mark" aria-hidden="true"></span>
          {{ title }}
        </h3>
        <p v-if="subtitle" class="chart-panel__subtitle">{{ subtitle }}</p>
      </div>
      <div v-if="$slots.extra" class="chart-panel__extra">
        <slot name="extra" />
      </div>
    </header>
    <div class="chart-panel__body">
      <slot />
    </div>
  </article>
</template>

<style scoped>
.chart-panel {
  --panel-accent: #0f9167;

  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 20px 20px 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
  transition:
    box-shadow 0.25s ease,
    border-color 0.25s ease;
}

.chart-panel:hover {
  border-color: #d8e7e0;
  box-shadow: var(--shadow-card-hover);
}

.chart-panel--green {
  --panel-accent: #0f9167;
}

.chart-panel--teal {
  --panel-accent: #1f9d84;
}

.chart-panel--amber {
  --panel-accent: #e2a23c;
}

.chart-panel--rose {
  --panel-accent: #d95d55;
}

.chart-panel--slate {
  --panel-accent: #5c9fb2;
}

.chart-panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  min-height: 42px;
}

.chart-panel__titles {
  min-width: 0;
}

.chart-panel__title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  color: var(--c-text);
  font-size: 14.5px;
  font-weight: 600;
  letter-spacing: 0.01em;
  line-height: 1.4;
}

.chart-panel__mark {
  flex: none;
  width: 3px;
  height: 14px;
  border-radius: 2px;
  background: var(--panel-accent);
}

.chart-panel__subtitle {
  margin: 5px 0 0 11px;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.55;
}

.chart-panel__extra {
  flex: none;
}

.chart-panel__body {
  flex: 1;
  min-width: 0;
  margin-top: 6px;
}

@media (max-width: 720px) {
  .chart-panel {
    padding: 16px 14px 10px;
  }
}
</style>
