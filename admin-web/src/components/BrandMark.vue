<script setup lang="ts">
import { computed, useId } from 'vue'

withDefaults(
  defineProps<{
    /** 正方形边长（px） */
    size?: number
  }>(),
  { size: 40 },
)

const gradientId = useId()
const gradientUrl = computed(() => `url(#${gradientId})`)
</script>

<template>
  <span class="brand-mark" :style="{ width: `${size}px`, height: `${size}px` }" aria-hidden="true">
    <svg viewBox="0 0 48 48" fill="none" xmlns="http://www.w3.org/2000/svg">
      <defs>
        <linearGradient :id="gradientId" x1="6" y1="3" x2="43" y2="46" gradientUnits="userSpaceOnUse">
          <stop stop-color="#27bb8d" />
          <stop offset="1" stop-color="#0a6a50" />
        </linearGradient>
      </defs>
      <rect width="48" height="48" rx="14" :fill="gradientUrl" />
      <path
        d="M12.5 24.8 24 14.5l11.5 10.3"
        stroke="#ffffff"
        stroke-width="2.8"
        stroke-linecap="round"
        stroke-linejoin="round"
      />
      <path
        d="M16.5 22.5v10.2h15V22.5"
        stroke="#ffffff"
        stroke-width="2.8"
        stroke-linecap="round"
        stroke-linejoin="round"
      />
      <path
        d="M24.1 32.5v-5.8c0-2.1 1.4-3.6 4.1-4.2-.1 3-1.5 4.4-4.1 4.4Z"
        fill="#a9f4d2"
      />
    </svg>
  </span>
</template>

<style scoped>
.brand-mark {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  filter: drop-shadow(0 6px 14px rgba(4, 43, 32, 0.18));
}

.brand-mark svg {
  display: block;
  width: 100%;
  height: 100%;
}
</style>
