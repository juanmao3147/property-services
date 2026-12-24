<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { Clock, Plus, Refresh, RefreshLeft, Search, View } from '@element-plus/icons-vue'
import PageEmpty from '@/components/PageEmpty.vue'
import StatusTag from '@/components/StatusTag.vue'
import { billingApi } from '@/api/billing'
import { isApiError } from '@/api/http'
import type { BillGenerateResult, BillQuery, BillVO } from '@/types/billing'
import type { CommunityOption } from '@/types/community'
import {
  BILL_STATUS_OPTIONS,
  FEE_TYPE_LABELS,
  FEE_TYPE_OPTIONS,
  PAY_METHOD_OPTIONS,
} from '@/utils/labels'
import { formatClock, formatDateTime, formatMoney, formatPeriod, toDateString } from '@/utils/format'

defineProps<{ communityOptions: CommunityOption[] }>()

function currentMonth(): string {
  return toDateString(new Date()).slice(0, 7)
}

/** 费用类型中文兜底（优先使用后端 feeTypeLabel）。 */
function getFeeTypeName(feeType: string, fallback?: string): string {
  return fallback || FEE_TYPE_LABELS[feeType] || feeType
}

/* -------------------------------------------------------------------------- */
/* 账单列表                                                                    */
/* -------------------------------------------------------------------------- */

const filters = reactive({
  communityId: null as number | null,
  feeType: '',
  period: '',
  status: '',
  keyword: '',
})

const page = ref(1)
const size = ref(10)
const total = ref(0)
const rows = ref<BillVO[]>([])
const loading = ref(false)
const errorMessage = ref('')
const lastUpdatedAt = ref<Date | null>(null)
let listSeq = 0

const unpaidOnPage = computed(
  () => rows.value.filter((row) => row.status === 'UNPAID' || row.status === 'OVERDUE').length,
)
const overdueOnPage = computed(() => rows.value.filter((row) => row.status === 'OVERDUE').length)
const paidOnPage = computed(() => rows.value.filter((row) => row.status === 'PAID').length)

function buildQuery(): BillQuery {
  const query: BillQuery = { page: page.value, size: size.value }
  if (filters.communityId) query.communityId = filters.communityId
  if (filters.feeType) query.feeType = filters.feeType
  if (filters.period) query.period = filters.period
  if (filters.status) query.status = filters.status
  if (filters.keyword.trim()) query.keyword = filters.keyword.trim()
  return query
}

async function loadList(): Promise<void> {
  const seq = ++listSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await billingApi.bills.list(buildQuery(), { silent: true })
    if (seq !== listSeq) return
    rows.value = result.list ?? []
    total.value = result.total ?? 0
    if (result.page) page.value = result.page
    lastUpdatedAt.value = new Date()
  } catch (error) {
    if (seq !== listSeq) return
    errorMessage.value = isApiError(error) ? error.message : '账单列表加载失败，请稍后重试'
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
  filters.status = ''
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

/* -------------------------------------------------------------------------- */
/* 账单详情                                                                    */
/* -------------------------------------------------------------------------- */

const detailVisible = ref(false)
const detail = ref<BillVO | null>(null)
const detailLoading = ref(false)
const detailError = ref('')
let detailSeq = 0

function openDetail(row: BillVO): void {
  detail.value = null
  detailError.value = ''
  detailVisible.value = true
  void loadDetail(row.id)
}

function reloadDetail(): void {
  if (detail.value?.id) void loadDetail(detail.value.id)
}

async function loadDetail(id: number): Promise<void> {
  const seq = ++detailSeq
  detailLoading.value = true
  detailError.value = ''
  try {
    const data = await billingApi.bills.detail(id, { silent: true })
    if (seq !== detailSeq) return
    detail.value = data
  } catch (error) {
    if (seq !== detailSeq) return
    detailError.value = isApiError(error) ? error.message : '账单详情加载失败，请稍后重试'
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

function handleDetailClosed(): void {
  detailSeq += 1
  detail.value = null
  detailError.value = ''
  detailLoading.value = false
}

function usageMain(bill: BillVO): string {
  return bill.feeType === 'PARKING' ? bill.spaceNo || '—' : bill.buildingName || '—'
}

function usageSub(bill: BillVO): string {
  return bill.feeType === 'PARKING' ? bill.plateNumber || '—' : bill.roomNo || '—'
}

/* -------------------------------------------------------------------------- */
/* 登记缴费                                                                    */
/* -------------------------------------------------------------------------- */

const payVisible = ref(false)
const payTarget = ref<BillVO | null>(null)
const payFormRef = ref<FormInstance>()
const payLoading = ref(false)
const payError = ref('')
const payForm = reactive({ payMethod: '', remark: '' })
const payRules: FormRules = {
  payMethod: [{ required: true, message: '请选择支付方式', trigger: 'change' }],
  remark: [{ max: 255, message: '备注不能超过 255 个字符', trigger: 'blur' }],
}

function openPay(row: BillVO): void {
  payTarget.value = row
  payForm.payMethod = ''
  payForm.remark = ''
  payError.value = ''
  payVisible.value = true
}

function resetPay(): void {
  payTarget.value = null
  payForm.payMethod = ''
  payForm.remark = ''
  payError.value = ''
  payFormRef.value?.clearValidate()
}

function actionErrorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

async function submitPay(): Promise<void> {
  if (!payTarget.value || payLoading.value) return
  if (payFormRef.value) {
    try {
      await payFormRef.value.validate()
    } catch {
      return
    }
  }
  const targetId = payTarget.value.id
  payLoading.value = true
  payError.value = ''
  try {
    await billingApi.bills.pay(
      targetId,
      { payMethod: payForm.payMethod, remark: payForm.remark },
      { silent: true },
    )
    payVisible.value = false
    ElMessage.success('缴费登记成功')
    await loadList()
    if (detailVisible.value && detail.value?.id === targetId) await loadDetail(targetId)
  } catch (error) {
    payError.value = actionErrorMessage(error, '登记缴费失败，请稍后重试')
    // 账单可能已被其他操作缴费/状态变化，刷新以展示最新状态
    await loadList()
    if (detailVisible.value && detail.value?.id === targetId) await loadDetail(targetId)
  } finally {
    payLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 生成月度账单                                                                */
/* -------------------------------------------------------------------------- */

const generateVisible = ref(false)
const generateFormRef = ref<FormInstance>()
const generateLoading = ref(false)
const generateError = ref('')
const generateForm = reactive({ period: currentMonth(), communityId: null as number | null })
const generateRules: FormRules = {
  period: [{ required: true, message: '请选择账期', trigger: 'change' }],
}
const generated = ref<BillGenerateResult | null>(null)

function disableFutureMonth(date: Date): boolean {
  const now = new Date()
  const endOfCurrentMonth = new Date(now.getFullYear(), now.getMonth() + 1, 0, 23, 59, 59, 999)
  return date.getTime() > endOfCurrentMonth.getTime()
}

function openGenerate(): void {
  generateForm.period = currentMonth()
  generateForm.communityId = filters.communityId
  generateError.value = ''
  generateVisible.value = true
}

function resetGenerate(): void {
  generateError.value = ''
  generateFormRef.value?.clearValidate()
}

async function submitGenerate(): Promise<void> {
  if (generateLoading.value) return
  if (generateFormRef.value) {
    try {
      await generateFormRef.value.validate()
    } catch {
      return
    }
  }
  if (generateForm.period > currentMonth()) {
    generateError.value = '账期不能晚于当前月份'
    return
  }
  generateLoading.value = true
  generateError.value = ''
  try {
    const result = await billingApi.bills.generate(
      { period: generateForm.period, communityId: generateForm.communityId ?? undefined },
      { silent: true },
    )
    generated.value = result
    generateVisible.value = false
    ElMessage.success(`账单生成完成：新生成 ${result.created} 张，跳过 ${result.skipped} 张`)
    await loadList()
  } catch (error) {
    generateError.value = actionErrorMessage(error, '生成月度账单失败，请稍后重试')
  } finally {
    generateLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 标记逾期                                                                    */
/* -------------------------------------------------------------------------- */

const overdueLoading = ref(false)
const overdueAffected = ref<number | null>(null)

async function handleMarkOverdue(): Promise<void> {
  if (overdueLoading.value) return
  try {
    await ElMessageBox.confirm(
      '将把到期日早于今天且仍为「待缴费」的账单标记为「已逾期」，并通知相关业主。重复执行不会重复通知。是否继续？',
      '标记逾期账单',
      { type: 'warning', confirmButtonText: '确认标记', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  overdueLoading.value = true
  try {
    const result = await billingApi.bills.markOverdue({ silent: true })
    overdueAffected.value = result.affected
    ElMessage.success(`已标记 ${result.affected} 张逾期账单`)
    await loadList()
  } catch (error) {
    ElMessage.error(actionErrorMessage(error, '标记逾期失败，请稍后重试'))
  } finally {
    overdueLoading.value = false
  }
}

function refreshAll(): void {
  void loadList()
  if (detailVisible.value && detail.value?.id) void loadDetail(detail.value.id)
}

onMounted(() => {
  void loadList()
})
</script>

<template>
  <div class="billing-tab">
    <div class="billing-toolbar">
      <div>
        <h3 class="billing-toolbar__title">账单管理</h3>
        <p class="billing-toolbar__sub">
          按月生成物业费、停车费账单，登记线下缴费；已缴清账单不可重复登记。
        </p>
      </div>
      <div class="billing-toolbar__actions">
        <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
        <el-button type="warning" plain :icon="Clock" :loading="overdueLoading" @click="handleMarkOverdue">
          标记逾期
        </el-button>
        <el-button type="primary" :icon="Plus" @click="openGenerate">生成月度账单</el-button>
      </div>
    </div>

    <!-- 筛选 -->
    <section class="billing-filter-card" aria-label="账单筛选">
      <div class="billing-filter-grid">
        <div class="billing-field">
          <label class="billing-field__label" for="bill-community">小区</label>
          <el-select
            id="bill-community"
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
          <label class="billing-field__label" for="bill-fee-type">费用类型</label>
          <el-select
            id="bill-fee-type"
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
          <label class="billing-field__label" for="bill-period">账期</label>
          <el-date-picker
            id="bill-period"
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
        <div class="billing-field">
          <label class="billing-field__label" for="bill-status">状态</label>
          <el-select
            id="bill-status"
            v-model="filters.status"
            placeholder="全部状态"
            clearable
            @change="handleSearch"
          >
            <el-option
              v-for="item in BILL_STATUS_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="billing-field billing-field--wide">
          <label class="billing-field__label" for="bill-keyword">关键字</label>
          <el-input
            id="bill-keyword"
            v-model="filters.keyword"
            placeholder="账单号 / 业主 / 房号 / 车位号"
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
      <span class="billing-stat"><span>筛选结果</span><b>{{ total }}</b><span>张</span></span>
      <span class="billing-stat billing-stat--warn"><span>本页待缴 / 逾期</span><b>{{ unpaidOnPage }}</b></span>
      <span class="billing-stat billing-stat--danger"><span>本页已逾期</span><b>{{ overdueOnPage }}</b></span>
      <span class="billing-stat billing-stat--ok"><span>本页已缴清</span><b>{{ paidOnPage }}</b></span>
    </div>

    <el-alert
      v-if="generated"
      class="billing-alert"
      type="success"
      show-icon
      :title="`月度账单生成完成 · ${formatPeriod(generated.period)}`"
      :description="`created：新生成 ${generated.created} 张 · skipped：跳过已存在 ${generated.skipped} 张 · totalAmount：本次新生成合计 ${formatMoney(generated.totalAmount)}`"
      @close="generated = null"
    />
    <el-alert
      v-if="overdueAffected !== null"
      class="billing-alert"
      type="warning"
      show-icon
      :title="`逾期标记完成：本次受影响（affected）${overdueAffected} 张账单`"
      :description="overdueAffected === 0 ? '当前没有到期日早于今天且仍为待缴费的账单。' : '相关业主已收到逾期提醒通知，列表已刷新。'"
      @close="overdueAffected = null"
    />

    <!-- 列表 -->
    <section class="billing-table-card" aria-label="账单列表">
      <header class="billing-table-head">
        <div>
          <h2 class="billing-table-title">账单列表</h2>
          <p class="billing-table-sub">共 {{ total }} 张账单，按创建时间倒序；查看详情可核对缴费记录。</p>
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
        :title="`账单加载失败：${errorMessage}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadList">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="loading"
        element-loading-text="正在加载账单…"
        :data="rows"
        row-key="id"
        stripe
        class="billing-table"
      >
        <el-table-column label="账单号" min-width="152" fixed="left">
          <template #default="{ row }">
            <el-button link type="primary" class="billing-order-link" @click="openDetail(row)">
              {{ row.billNo }}
            </el-button>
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
        <el-table-column label="房屋 / 车位" min-width="118">
          <template #default="{ row }">
            <div class="billing-cell-main">{{ usageMain(row) }}</div>
            <div class="billing-cell-sub">{{ usageSub(row) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="金额" min-width="104" align="right">
          <template #default="{ row }">
            <span class="billing-amount">{{ formatMoney(row.amount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="到期日" min-width="102">
          <template #default="{ row }">{{ row.dueDate || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" min-width="90">
          <template #default="{ row }">
            <StatusTag type="billStatus" :value="row.status" :fallback="row.statusLabel" />
          </template>
        </el-table-column>
        <el-table-column label="缴费时间" min-width="140">
          <template #default="{ row }">
            <template v-if="row.paidAt">
              <div class="billing-cell-main">{{ formatDateTime(row.paidAt, 'YYYY-MM-DD') }}</div>
              <div class="billing-cell-sub">{{ formatDateTime(row.paidAt, 'HH:mm:ss') }}</div>
            </template>
            <span v-else class="billing-cell-muted">未缴费</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="128" fixed="right">
          <template #default="{ row }">
            <div class="billing-row-actions">
              <el-button link type="primary" size="small" :icon="View" @click="openDetail(row)">
                详情
              </el-button>
              <el-button
                v-if="row.status === 'UNPAID' || row.status === 'OVERDUE'"
                link
                type="primary"
                size="small"
                @click="openPay(row)"
              >
                登记缴费
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="errorMessage ? '账单加载失败' : '暂无符合条件的账单'"
            :hint="errorMessage ? '请点击上方重新加载，或稍后重试。' : '可调整小区、费用类型、账期、状态或关键字，或先生成月度账单。'"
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

    <!-- 账单详情 -->
    <el-drawer v-model="detailVisible" class="billing-drawer" size="680px" @closed="handleDetailClosed">
      <template #header>
        <div class="billing-drawer-head">
          <p class="billing-drawer-eyebrow">费用账单 · {{ detail?.billNo || '账单详情' }}</p>
          <h2 class="billing-drawer-title">
            {{ detail ? `${detail.ownerName || '业主'} · ${formatPeriod(detail.period)}${getFeeTypeName(detail.feeType)}` : '账单详情' }}
          </h2>
          <div v-if="detail" class="billing-drawer-tags">
            <StatusTag type="billStatus" :value="detail.status" :fallback="detail.statusLabel" />
            <StatusTag type="feeType" :value="detail.feeType" :fallback="detail.feeTypeLabel" />
            <el-tag v-if="detail.status === 'OVERDUE'" type="danger" size="small" effect="light" round>已逾期</el-tag>
          </div>
        </div>
      </template>

      <div v-loading="detailLoading" element-loading-text="正在加载账单详情…" class="billing-drawer-body">
        <el-alert
          v-if="detailError"
          type="error"
          show-icon
          :closable="false"
          :title="`详情加载失败：${detailError}`"
          class="billing-detail-alert"
        >
          <el-button size="small" :icon="Refresh" @click="reloadDetail">重新加载</el-button>
        </el-alert>

        <template v-if="detail">
          <el-alert
            v-if="detail.status === 'OVERDUE'"
            type="warning"
            show-icon
            :closable="false"
            class="billing-detail-alert"
            title="该账单已逾期"
            :description="`到期日为 ${detail.dueDate}，请及时联系业主登记缴费。`"
          />

          <section class="billing-detail-section">
            <h3 class="billing-detail-title">账单信息</h3>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="账单号">{{ detail.billNo }}</el-descriptions-item>
              <el-descriptions-item label="业主">{{ detail.ownerName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="小区">{{ detail.communityName }}</el-descriptions-item>
              <el-descriptions-item label="费用类型">
                {{ getFeeTypeName(detail.feeType, detail.feeTypeLabel) }}
              </el-descriptions-item>
              <el-descriptions-item label="账期">{{ formatPeriod(detail.period) }}</el-descriptions-item>
              <el-descriptions-item label="金额">
                <span class="billing-amount">{{ formatMoney(detail.amount) }}</span>
              </el-descriptions-item>
              <el-descriptions-item v-if="detail.feeType === 'PARKING'" label="车位 / 车牌">
                {{ detail.spaceNo || '—' }} · {{ detail.plateNumber || '—' }}
              </el-descriptions-item>
              <el-descriptions-item v-else label="房屋">
                {{ detail.buildingName || '—' }} · {{ detail.roomNo || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="到期日">{{ detail.dueDate }}</el-descriptions-item>
              <el-descriptions-item label="当前状态">
                <StatusTag type="billStatus" :value="detail.status" :fallback="detail.statusLabel" />
              </el-descriptions-item>
              <el-descriptions-item label="缴费时间">
                {{ formatDateTime(detail.paidAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
              <el-descriptions-item label="生成时间">
                {{ formatDateTime(detail.generatedAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
              <el-descriptions-item label="账单说明" :span="2">
                {{ detail.description || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="创建时间">
                {{ formatDateTime(detail.createdAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
              <el-descriptions-item label="更新时间">
                {{ formatDateTime(detail.updatedAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
            </el-descriptions>
          </section>

          <section class="billing-detail-section">
            <h3 class="billing-detail-title">缴费信息</h3>
            <div v-if="detail.payment" class="billing-payment-box">
              <el-descriptions :column="2" border size="small">
                <el-descriptions-item label="缴费单号">{{ detail.payment.paymentNo }}</el-descriptions-item>
                <el-descriptions-item label="缴费状态">
                  {{ detail.payment.status === 'SUCCESS' ? '缴费成功' : detail.payment.status }}
                </el-descriptions-item>
                <el-descriptions-item label="支付方式">
                  <StatusTag
                    type="payMethod"
                    :value="detail.payment.payMethod"
                    :fallback="detail.payment.payMethodLabel"
                  />
                </el-descriptions-item>
                <el-descriptions-item label="缴费金额">
                  <span class="billing-amount">{{ formatMoney(detail.payment.amount) }}</span>
                </el-descriptions-item>
                <el-descriptions-item label="缴费时间" :span="2">
                  {{ formatDateTime(detail.payment.paidAt, 'YYYY-MM-DD HH:mm:ss') }}
                </el-descriptions-item>
                <el-descriptions-item label="备注" :span="2">
                  {{ detail.payment.remark || '—' }}
                </el-descriptions-item>
              </el-descriptions>
            </div>
            <div v-else class="billing-empty-box">
              <span>该账单尚未缴费，暂无缴费记录。</span>
              <el-button
                v-if="detail.status === 'UNPAID' || detail.status === 'OVERDUE'"
                type="primary"
                size="small"
                @click="openPay(detail)"
              >
                登记缴费
              </el-button>
            </div>
          </section>
        </template>

        <div v-else-if="!detailLoading && !detailError" class="billing-detail-empty">
          <PageEmpty description="暂无账单详情" />
        </div>
      </div>

      <template #footer>
        <div class="billing-drawer-footer">
          <el-button @click="detailVisible = false">关闭</el-button>
          <el-button
            v-if="detail && (detail.status === 'UNPAID' || detail.status === 'OVERDUE')"
            type="primary"
            @click="openPay(detail)"
          >
            登记缴费
          </el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 登记缴费 -->
    <el-dialog
      v-model="payVisible"
      :title="`登记缴费 · ${payTarget?.billNo ?? ''}`"
      width="520px"
      :close-on-click-modal="false"
      @closed="resetPay"
    >
      <el-alert
        v-if="payError"
        :title="payError"
        type="error"
        :closable="false"
        show-icon
        class="billing-dialog-error"
      />
      <div v-if="payTarget" class="billing-dialog-summary">
        <span>业主：<b>{{ payTarget.ownerName || '—' }}</b></span>
        <span>账期：<b>{{ formatPeriod(payTarget.period) }}</b></span>
        <span>应缴金额：<b>{{ formatMoney(payTarget.amount) }}</b></span>
      </div>
      <el-form
        ref="payFormRef"
        :model="payForm"
        :rules="payRules"
        label-position="top"
        @submit.prevent="submitPay"
      >
        <el-form-item label="支付方式" prop="payMethod">
          <el-select v-model="payForm.payMethod" placeholder="请选择支付方式" style="width: 100%">
            <el-option
              v-for="item in PAY_METHOD_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="备注（选填）" prop="remark">
          <el-input
            v-model="payForm.remark"
            type="textarea"
            :rows="3"
            placeholder="例如：线下现金缴费，已开具收据。"
            maxlength="255"
            show-word-limit
          />
        </el-form-item>
        <p class="billing-form-hint">
          登记后账单状态变为「已缴清」并生成缴费记录，金额按账单应缴金额全额登记，不可修改。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="payVisible = false">取消</el-button>
        <el-button type="primary" :loading="payLoading" @click="submitPay">确认登记缴费</el-button>
      </template>
    </el-dialog>

    <!-- 生成月度账单 -->
    <el-dialog
      v-model="generateVisible"
      title="生成月度账单"
      width="540px"
      :close-on-click-modal="false"
      @closed="resetGenerate"
    >
      <el-alert
        v-if="generateError"
        :title="generateError"
        type="error"
        :closable="false"
        show-icon
        class="billing-dialog-error"
      />
      <el-form
        ref="generateFormRef"
        :model="generateForm"
        :rules="generateRules"
        label-position="top"
        @submit.prevent="submitGenerate"
      >
        <el-form-item label="账期" prop="period">
          <el-date-picker
            v-model="generateForm.period"
            type="month"
            value-format="YYYY-MM"
            format="YYYY-MM"
            placeholder="选择账期"
            :clearable="false"
            :editable="false"
            :disabled-date="disableFutureMonth"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="小区（选填，默认全部小区）">
          <el-select v-model="generateForm.communityId" placeholder="全部小区" clearable filterable style="width: 100%">
            <el-option
              v-for="item in communityOptions"
              :key="item.id"
              :label="item.name"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <p class="billing-form-hint">
          生成规则：物业费按「房屋面积 × 生效中的物业费单价」计算；停车费按生效中的停车费单价计算。
          仅使用生效中（ACTIVE）的收费标准；已存在的账单会自动跳过（幂等）；账期不能晚于当前月份。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="generateVisible = false">取消</el-button>
        <el-button type="primary" :loading="generateLoading" @click="submitGenerate">确认生成</el-button>
      </template>
    </el-dialog>
  </div>
</template>
