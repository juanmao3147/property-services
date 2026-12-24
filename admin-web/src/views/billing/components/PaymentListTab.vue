<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import PageEmpty from '@/components/PageEmpty.vue'
import StatusTag from '@/components/StatusTag.vue'
import { billingApi } from '@/api/billing'
import { isApiError } from '@/api/http'
import type { PaymentQuery, PaymentVO } from '@/types/billing'
import type { CommunityOption } from '@/types/community'
import { FEE_TYPE_OPTIONS } from '@/utils/labels'
import { formatClock, formatDateTime, formatMoney, formatPeriod, sumBy } from '@/utils/format'

defineProps<{ communityOptions: CommunityOption[] }>()

const filters = reactive({
  communityId: null as number | null,
  feeType: '',
  period: '',
  keyword: '',
})

const page = ref(1)
const size = ref(10)
const total = ref(0)
const rows = ref<PaymentVO[]>([])
const loading = ref(false)
const errorMessage = ref('')
const lastUpdatedAt = ref<Date | null>(null)
let listSeq = 0

const pageAmount = computed(() => sumBy(rows.value, (row) => Number(row.amount) || 0))

function buildQuery(): PaymentQuery {
  const query: PaymentQuery = { page: page.value, size: size.value }
  if (filters.communityId) query.communityId = filters.communityId
  if (filters.feeType) query.feeType = filters.feeType
  if (filters.period) query.period = filters.period
  if (filters.keyword.trim()) query.keyword = filters.keyword.trim()
  return query
}

async function loadList(): Promise<void> {
  const seq = ++listSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await billingApi.payments.list(buildQuery(), { silent: true })
    if (seq !== listSeq) return
    rows.value = result.list ?? []
    total.value = result.total ?? 0
    if (result.page) page.value = result.page
    lastUpdatedAt.value = new Date()
  } catch (error) {
    if (seq !== listSeq) return
    errorMessage.value = isApiError(error) ? error.message : '缴费记录加载失败，请稍后重试'
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function handleSearch(): void {
  page.value = 1
  void loadList()
}

function handleReset(): void {
  filters.communityId = null
  filters.feeType = ''
  filters.period = ''
  filters.keyword = ''
  page.value = 1
  void loadList()
}

function handlePageChange(next: number): void {
  page.value = next
  void loadList()
}

function handleSizeChange(next: number): void {
  size.value = next
  page.value = 1
  void loadList()
}

onMounted(() => {
  void loadList()
})
</script>

<template>
  <div class="billing-tab">
    <div class="billing-toolbar">
      <div>
        <h3 class="billing-toolbar__title">缴费记录</h3>
        <p class="billing-toolbar__sub">
          查看所有已登记缴费流水，按缴费时间倒序；记录由「登记缴费」自动生成，不支持修改或删除。
        </p>
      </div>
      <div class="billing-toolbar__actions">
        <el-button :icon="Refresh" :loading="loading" @click="loadList">刷新</el-button>
      </div>
    </div>

    <section class="billing-filter-card" aria-label="缴费记录筛选">
      <div class="billing-filter-grid">
        <div class="billing-field">
          <label class="billing-field__label" for="payment-community">小区</label>
          <el-select
            id="payment-community"
            v-model="filters.communityId"
            placeholder="全部小区"
            clearable
            filterable
            @change="handleSearch"
          >
            <el-option
              v-for="item in communityOptions"
              :key="item.id"
              :label="item.name"
              :value="item.id"
            />
          </el-select>
        </div>
        <div class="billing-field">
          <label class="billing-field__label" for="payment-fee-type">费用类型</label>
          <el-select
            id="payment-fee-type"
            v-model="filters.feeType"
            placeholder="全部类型"
            clearable
            @change="handleSearch"
          >
            <el-option
              v-for="item in FEE_TYPE_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="billing-field">
          <label class="billing-field__label" for="payment-period">账期</label>
          <el-date-picker
            id="payment-period"
            v-model="filters.period"
            type="month"
            value-format="YYYY-MM"
            format="YYYY-MM"
            placeholder="全部账期"
            clearable
            :editable="false"
            @change="handleSearch"
          />
        </div>
        <div class="billing-field billing-field--wide">
          <label class="billing-field__label" for="payment-keyword">关键字</label>
          <el-input
            id="payment-keyword"
            v-model="filters.keyword"
            placeholder="缴费单号 / 账单号 / 业主 / 房号"
            clearable
            :prefix-icon="Search"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </div>
        <div class="billing-actions">
          <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
          <el-button :icon="RefreshLeft" @click="handleReset">重置</el-button>
        </div>
      </div>
    </section>

    <div class="billing-stats" aria-label="当前列表概览">
      <span class="billing-stat"><span>筛选结果</span><b>{{ total }}</b><span>笔</span></span>
      <span class="billing-stat billing-stat--ok">
        <span>本页缴费合计</span><b>{{ formatMoney(pageAmount) }}</b>
      </span>
    </div>

    <section class="billing-table-card" aria-label="缴费记录列表">
      <header class="billing-table-head">
        <div>
          <h2 class="billing-table-title">缴费流水</h2>
          <p class="billing-table-sub">共 {{ total }} 笔缴费记录，按缴费时间倒序。</p>
        </div>
        <span class="billing-table-meta">
          <template v-if="lastUpdatedAt">更新于 {{ formatClock(lastUpdatedAt) }}</template>
        </span>
      </header>

      <el-alert
        v-if="errorMessage"
        class="billing-inline-alert"
        type="error"
        show-icon
        :closable="false"
        :title="`缴费记录加载失败：${errorMessage}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadList">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="loading"
        element-loading-text="正在加载缴费记录…"
        :data="rows"
        row-key="id"
        stripe
        class="billing-table"
      >
        <el-table-column label="缴费单号" min-width="158" fixed="left">
          <template #default="{ row }">
            <span class="billing-order-link">{{ row.paymentNo }}</span>
          </template>
        </el-table-column>
        <el-table-column label="账单号" min-width="150">
          <template #default="{ row }">
            <span class="billing-order-link">{{ row.billNo }}</span>
          </template>
        </el-table-column>
        <el-table-column label="业主" min-width="86">
          <template #default="{ row }">{{ row.ownerName || '—' }}</template>
        </el-table-column>
        <el-table-column label="小区" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.communityName }}</template>
        </el-table-column>
        <el-table-column label="费用类型" min-width="88">
          <template #default="{ row }">
            <StatusTag type="feeType" :value="row.feeType" :fallback="row.feeTypeLabel" />
          </template>
        </el-table-column>
        <el-table-column label="账期" min-width="100">
          <template #default="{ row }">{{ formatPeriod(row.period) }}</template>
        </el-table-column>
        <el-table-column label="金额" min-width="104" align="right">
          <template #default="{ row }">
            <span class="billing-amount">{{ formatMoney(row.amount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="支付方式" min-width="92">
          <template #default="{ row }">
            <StatusTag type="payMethod" :value="row.payMethod" :fallback="row.payMethodLabel" />
          </template>
        </el-table-column>
        <el-table-column label="缴费时间" min-width="146">
          <template #default="{ row }">
            <div class="billing-cell-main">{{ formatDateTime(row.paidAt, 'YYYY-MM-DD') }}</div>
            <div class="billing-cell-sub">{{ formatDateTime(row.paidAt, 'HH:mm:ss') }}</div>
          </template>
        </el-table-column>
        <el-table-column label="备注" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="row.remark ? '' : 'billing-cell-muted'">{{ row.remark || '—' }}</span>
          </template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="errorMessage ? '缴费记录加载失败' : '暂无符合条件的缴费记录'"
            :hint="errorMessage ? '请点击上方重新加载，或稍后重试。' : '可调整小区、费用类型、账期或关键字；在「账单列表」登记缴费后会生成记录。'"
          />
        </template>
      </el-table>

      <div v-if="total > 0" class="billing-pager">
        <span class="billing-pager__total">
          共 {{ total }} 条 · 第 {{ page }} / {{ Math.max(1, Math.ceil(total / size)) }} 页
        </span>
        <el-pagination
          :current-page="page"
          :page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="sizes, prev, pager, next, jumper"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </section>
  </div>
</template>
