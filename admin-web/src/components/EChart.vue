<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import * as echarts from 'echarts'
import type { ECharts, EChartsOption } from 'echarts'
import PageEmpty from '@/components/PageEmpty.vue'

/**
 * ECharts 通用封装（供 Dashboard 与后续业务页复用）：
 * - 初始化 / 卸载 dispose
 * - `option` 深度变化时 setOption(notMerge)
 * - ResizeObserver + window.resize 自适应
 * - 空数据时显示 el-empty（通过 `empty` 控制），不会用 0 值假图表占位
 *
 * 用法：
 * ```vue
 * <EChart :option="option" :height="300" :empty="!rows.length" empty-text="暂无数据" aria-label="报修趋势" />
 * ```
 * option 类型为 ECharts 官方 `EChartsOption`；图表容器宽度自适应父级，高度由 `height` 指定。
 */
const props = withDefaults(
  defineProps<{
    option: EChartsOption
    /** 图表高度，数字按 px 处理 */
    height?: number | string
    /** 空数据态：为 true 时显示 el-empty 并暂停渲染 */
    empty?: boolean
    emptyText?: string
    /** 无障碍描述（读屏用） */
    ariaLabel?: string
  }>(),
  {
    height: 300,
    empty: false,
    emptyText: '暂无数据',
    ariaLabel: '统计图表',
  },
)

const chartEl = ref<HTMLDivElement | null>(null)
const chart = shallowRef<ECharts | null>(null)
let resizeObserver: ResizeObserver | null = null
let resizeFrame = 0

const chartStyle = computed(() => {
  const height = props.height
  if (typeof height === 'number') return { height: `${height}px` }
  // 兼容 `height="300"` 这类字符串写法（缺少单位时按 px 处理）
  return { height: /^\d+(\.\d+)?$/.test(height.trim()) ? `${height}px` : height }
})

/** 初始化并渲染；容器尚未完成布局（宽高为 0）时返回 false，由 ResizeObserver 稍后补初始化 */
function initChart(): boolean {
  if (props.empty || !chartEl.value) return false
  if (chartEl.value.clientWidth === 0 || chartEl.value.clientHeight === 0) return false
  if (!chart.value || chart.value.isDisposed()) {
    chart.value = echarts.init(chartEl.value)
  }
  chart.value.setOption(props.option, { notMerge: true })
  return true
}

function resizeChart(): void {
  if (resizeFrame) cancelAnimationFrame(resizeFrame)
  resizeFrame = requestAnimationFrame(() => {
    resizeFrame = 0
    if (props.empty || !chartEl.value) return
    const { clientWidth, clientHeight } = chartEl.value
    if (clientWidth === 0 || clientHeight === 0) return
    if (!chart.value || chart.value.isDisposed()) {
      // 首次可见（例如从空态切换 / 布局稳定后）时补初始化
      initChart()
      return
    }
    chart.value.resize()
  })
}

async function refreshChart(): Promise<void> {
  await nextTick()
  if (props.empty) {
    chart.value?.clear()
    return
  }
  initChart()
  resizeChart()
}

onMounted(() => {
  if (typeof ResizeObserver !== 'undefined' && chartEl.value) {
    resizeObserver = new ResizeObserver(resizeChart)
    resizeObserver.observe(chartEl.value)
  }
  window.addEventListener('resize', resizeChart)
  void refreshChart()
})

watch(
  [() => props.option, () => props.empty],
  () => {
    void refreshChart()
  },
  { deep: true },
)

onBeforeUnmount(() => {
  if (resizeFrame) cancelAnimationFrame(resizeFrame)
  resizeObserver?.disconnect()
  resizeObserver = null
  window.removeEventListener('resize', resizeChart)
  chart.value?.dispose()
  chart.value = null
})
</script>

<template>
  <div class="echart" :style="chartStyle">
    <div
      v-show="!empty"
      ref="chartEl"
      class="echart__canvas"
      role="img"
      :aria-label="ariaLabel"
    ></div>
    <div v-if="empty" class="echart__empty">
      <PageEmpty :description="emptyText" :image-size="76" />
    </div>
  </div>
</template>

<style scoped>
.echart {
  position: relative;
  width: 100%;
  min-width: 0;
}

.echart__canvas {
  width: 100%;
  height: 100%;
}

.echart__empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 8px;
}

.echart__empty :deep(.page-empty) {
  padding: 0;
}

.echart__empty :deep(.el-empty) {
  padding: 0;
}

.echart__empty :deep(.el-empty__image) {
  width: 76px;
}
</style>
