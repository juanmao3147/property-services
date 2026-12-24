<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { Refresh, RefreshLeft, Search, Timer, View } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusTag from '@/components/StatusTag.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import { repairApi } from '@/api/repairs'
import { isApiError } from '@/api/http'
import { communityApi } from '@/api/community'
import { useAuthStore } from '@/stores/auth'
import type { RepairQuery, RepairSlaScanResult, RepairVO } from '@/types/repair'
import { REPAIR_ACTIVE_STATUSES } from '@/types/repair'
import {
  REPAIR_URGENCY_OPTIONS,
  REPAIR_STATUS_OPTIONS,
  getStatusLabel,
  getStatusMeta,
  ROLE_LABELS,
} from '@/utils/labels'
import { formatClock, formatDateTime, maskPhone } from '@/utils/format'

const auth = useAuthStore()

/* -------------------------------------------------------------------------- */
/* 列表筛选                                                                    */
/* -------------------------------------------------------------------------- */

const communityOptions = ref<{ id: number; name: string }[]>([])
const communitiesLoading = ref(false)

const filters = reactive({
  keyword: '',
  status: '',
  urgency: '',
  communityId: null as number | null,
  overdueOnly: false,
})

const page = ref(1)
const size = ref(10)
const total = ref(0)
const rows = ref<RepairVO[]>([])
const loading = ref(false)
const errorMessage = ref('')
const lastUpdatedAt = ref<Date | null>(null)
let listSeq = 0

const statusOptions = REPAIR_STATUS_OPTIONS
const urgencyOptions = REPAIR_URGENCY_OPTIONS

const activeStatuses: readonly string[] = REPAIR_ACTIVE_STATUSES

const pendingOnPage = computed(() => rows.value.filter((row) => row.status === 'PENDING').length)
const overdueOnPage = computed(() => rows.value.filter((row) => row.overdue).length)
const escalatedOnPage = computed(() => rows.value.filter((row) => row.escalated).length)

function isActiveStatus(status: string): boolean {
  return activeStatuses.includes(status)
}

function buildQuery(): RepairQuery {
  const query: RepairQuery = { page: page.value, size: size.value }
  if (filters.keyword.trim()) query.keyword = filters.keyword.trim()
  if (filters.status) query.status = filters.status
  if (filters.urgency) query.urgency = filters.urgency
  if (filters.communityId) query.communityId = filters.communityId
  if (filters.overdueOnly) query.overdueOnly = true
  return query
}

async function loadList(): Promise<void> {
  const seq = ++listSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await repairApi.list(buildQuery(), { silent: true })
    if (seq !== listSeq) return
    rows.value = result.list ?? []
    total.value = result.total ?? 0
    if (result.page) page.value = result.page
    lastUpdatedAt.value = new Date()
  } catch (error) {
    if (seq !== listSeq) return
    errorMessage.value = isApiError(error) ? error.message : '报修工单加载失败，请稍后重试'
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

async function loadCommunities(): Promise<void> {
  communitiesLoading.value = true
  try {
    const list = await communityApi.list({ silent: true })
    communityOptions.value = (list ?? []).map((item) => ({ id: item.id, name: item.name }))
  } catch {
    // 小区下拉静默降级：不影响工单列表主流程
  } finally {
    communitiesLoading.value = false
  }
}

function handleSearch(): void {
  page.value = 1
  void loadList()
}

function handleReset(): void {
  filters.keyword = ''
  filters.status = ''
  filters.urgency = ''
  filters.communityId = null
  filters.overdueOnly = false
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

function refreshAll(): void {
  if (!communityOptions.value.length) void loadCommunities()
  void loadList()
  if (detailVisible.value && detail.value?.id) void loadDetail(detail.value.id)
}

/* -------------------------------------------------------------------------- */
/* 详情抽屉                                                                    */
/* -------------------------------------------------------------------------- */

const detailVisible = ref(false)
const detail = ref<RepairVO | null>(null)
const detailLoading = ref(false)
const detailError = ref('')
let detailSeq = 0

const sortedEvents = computed(() =>
  [...(detail.value?.events ?? [])].sort((a, b) => String(a.createdAt).localeCompare(String(b.createdAt))),
)

const canAcceptDetail = computed(() => detail.value?.status === 'PENDING')
const canStartDetail = computed(
  () => detail.value?.status === 'ASSIGNED' || detail.value?.status === 'REWORK',
)
const canCompleteDetail = computed(() => detail.value?.status === 'PROCESSING')
const canEscalateDetail = computed(
  () =>
    auth.isAdmin &&
    !!detail.value &&
    isActiveStatus(detail.value.status) &&
    !detail.value.escalated,
)

function openDetail(row: Pick<RepairVO, 'id'>): void {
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
    const data = await repairApi.detail(id, { silent: true })
    if (seq !== detailSeq) return
    detail.value = data
  } catch (error) {
    if (seq !== detailSeq) return
    detailError.value = isApiError(error) ? error.message : '工单详情加载失败，请稍后重试'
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

/** 写操作成功后刷新列表；若详情抽屉正展示该工单则同步刷新详情。 */
async function reloadAfterMutation(targetId: number): Promise<void> {
  await loadList()
  if (detailVisible.value && detail.value?.id === targetId) {
    await loadDetail(targetId)
  }
}

function eventTone(eventType: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  return getStatusMeta('repairEvent', eventType)?.type ?? 'info'
}

function roleText(role: string | null | undefined): string {
  if (!role) return ''
  if (role === 'SYSTEM') return '系统'
  return ROLE_LABELS[role] ?? role
}

function operatorText(name: string | null | undefined, role?: string | null): string {
  const label = roleText(role)
  const safeName = name || (role === 'SYSTEM' ? '系统' : '未知操作人')
  return label ? `${safeName}（${label}）` : safeName
}

/* -------------------------------------------------------------------------- */
/* 通用操作：开始维修                                                          */
/* -------------------------------------------------------------------------- */

const rowActionLoading = ref<number | null>(null)

function actionErrorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

async function handleStart(row: RepairVO): Promise<void> {
  if (rowActionLoading.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认为工单 ${row.orderNo} 开始维修？开始后工单将进入「维修中」，并按处理时限继续计时。`,
      '开始维修',
      { type: 'warning', confirmButtonText: '确认开始维修', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  rowActionLoading.value = row.id
  try {
    await repairApi.start(row.id, { silent: true })
    ElMessage.success('已开始维修')
    await reloadAfterMutation(row.id)
  } catch (error) {
    ElMessage.error(actionErrorMessage(error, '开始维修失败，请稍后重试'))
    await reloadAfterMutation(row.id)
  } finally {
    rowActionLoading.value = null
  }
}

/* -------------------------------------------------------------------------- */
/* 接单派工对话框                                                              */
/* -------------------------------------------------------------------------- */

const acceptVisible = ref(false)
const acceptTarget = ref<RepairVO | null>(null)
const acceptFormRef = ref<FormInstance>()
const acceptLoading = ref(false)
const acceptError = ref('')
const acceptForm = reactive({ workerName: '' })
const acceptRules: FormRules = {
  workerName: [{ max: 50, message: '维修人姓名不能超过 50 个字符', trigger: 'blur' }],
}

function openAccept(row: Pick<RepairVO, 'id' | 'orderNo'>): void {
  acceptTarget.value = row as RepairVO
  acceptForm.workerName = ''
  acceptError.value = ''
  acceptVisible.value = true
}

function resetAccept(): void {
  acceptTarget.value = null
  acceptForm.workerName = ''
  acceptError.value = ''
  acceptFormRef.value?.clearValidate()
}

async function submitAccept(): Promise<void> {
  if (!acceptTarget.value || acceptLoading.value) return
  if (acceptFormRef.value) {
    try {
      await acceptFormRef.value.validate()
    } catch {
      return
    }
  }
  const targetId = acceptTarget.value.id
  acceptLoading.value = true
  acceptError.value = ''
  try {
    await repairApi.accept(targetId, { workerName: acceptForm.workerName }, { silent: true })
    acceptVisible.value = false
    ElMessage.success('接单派工成功')
    await reloadAfterMutation(targetId)
  } catch (error) {
    acceptError.value = actionErrorMessage(error, '接单派工失败，请稍后重试')
  } finally {
    acceptLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 提交完工对话框                                                              */
/* -------------------------------------------------------------------------- */

const completeVisible = ref(false)
const completeTarget = ref<RepairVO | null>(null)
const completeFormRef = ref<FormInstance>()
const completeLoading = ref(false)
const completeError = ref('')
const completeForm = reactive({ repairResult: '' })
const completeRules: FormRules = {
  repairResult: [
    { required: true, whitespace: true, message: '请填写维修结果', trigger: 'blur' },
    { max: 2000, message: '维修结果不能超过 2000 个字符', trigger: 'blur' },
  ],
}

function openComplete(row: Pick<RepairVO, 'id' | 'orderNo'>): void {
  completeTarget.value = row as RepairVO
  completeForm.repairResult = ''
  completeError.value = ''
  completeVisible.value = true
}

function resetComplete(): void {
  completeTarget.value = null
  completeForm.repairResult = ''
  completeError.value = ''
  completeFormRef.value?.clearValidate()
}

async function submitComplete(): Promise<void> {
  if (!completeTarget.value || completeLoading.value) return
  if (completeFormRef.value) {
    try {
      await completeFormRef.value.validate()
    } catch {
      return
    }
  }
  const targetId = completeTarget.value.id
  completeLoading.value = true
  completeError.value = ''
  try {
    await repairApi.complete(
      targetId,
      { repairResult: completeForm.repairResult.trim() },
      { silent: true },
    )
    completeVisible.value = false
    ElMessage.success('维修结果已提交，等待业主确认')
    await reloadAfterMutation(targetId)
  } catch (error) {
    completeError.value = actionErrorMessage(error, '提交完工失败，请稍后重试')
  } finally {
    completeLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* ADMIN：升级督办                                                             */
/* -------------------------------------------------------------------------- */

const escalateVisible = ref(false)
const escalateTarget = ref<RepairVO | null>(null)
const escalateFormRef = ref<FormInstance>()
const escalateLoading = ref(false)
const escalateError = ref('')
const escalateForm = reactive({ reason: '' })
const escalateRules: FormRules = {
  reason: [{ max: 500, message: '升级原因不能超过 500 个字符', trigger: 'blur' }],
}

function openEscalate(row: Pick<RepairVO, 'id' | 'orderNo'>): void {
  escalateTarget.value = row as RepairVO
  escalateForm.reason = ''
  escalateError.value = ''
  escalateVisible.value = true
}

function resetEscalate(): void {
  escalateTarget.value = null
  escalateForm.reason = ''
  escalateError.value = ''
  escalateFormRef.value?.clearValidate()
}

async function submitEscalate(): Promise<void> {
  if (!escalateTarget.value || escalateLoading.value) return
  if (escalateFormRef.value) {
    try {
      await escalateFormRef.value.validate()
    } catch {
      return
    }
  }
  const targetId = escalateTarget.value.id
  escalateLoading.value = true
  escalateError.value = ''
  try {
    await repairApi.escalate(targetId, { reason: escalateForm.reason }, { silent: true })
    escalateVisible.value = false
    ElMessage.success('工单已升级督办')
    await reloadAfterMutation(targetId)
  } catch (error) {
    escalateError.value = actionErrorMessage(error, '升级督办失败，请稍后重试')
  } finally {
    escalateLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* ADMIN：手动 SLA 超时扫描                                                    */
/* -------------------------------------------------------------------------- */

const slaLoading = ref(false)
const slaResult = ref<RepairSlaScanResult | null>(null)

async function handleSlaScan(): Promise<void> {
  if (slaLoading.value) return
  try {
    await ElMessageBox.confirm(
      '将立即扫描全部活跃报修工单的 SLA 时限：对超时未提醒的工单发送提醒，对严重超时且尚未升级的工单执行升级督办。是否继续？',
      'SLA 超时扫描',
      { type: 'warning', confirmButtonText: '开始扫描', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  slaLoading.value = true
  try {
    const result = await repairApi.slaScan({ silent: true })
    slaResult.value = result
    ElMessageBox.alert(
      `本次扫描结果：发送超时提醒 ${result.reminded} 条，升级督办 ${result.escalated} 条。扫描时间：${formatDateTime(result.scannedAt, 'YYYY-MM-DD HH:mm:ss')}`,
      'SLA 超时扫描完成',
      { confirmButtonText: '知道了', type: 'success' },
    ).catch(() => undefined)
    await loadList()
    if (detailVisible.value && detail.value?.id) await loadDetail(detail.value.id)
  } catch (error) {
    ElMessage.error(actionErrorMessage(error, 'SLA 超时扫描失败，请稍后重试'))
  } finally {
    slaLoading.value = false
  }
}

onMounted(() => {
  void loadCommunities()
  void loadList()
})
</script>

<template>
  <div class="ops-page">
    <PageHeader
      eyebrow="物业业务"
      title="报修工单"
      description="跟踪报修工单从受理、派工、维修到业主确认评价的全流程，及时处理超时与升级工单。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
        <el-button
          v-if="auth.isAdmin"
          type="warning"
          plain
          :icon="Timer"
          :loading="slaLoading"
          :disabled="slaLoading"
          @click="handleSlaScan"
        >
          SLA 超时扫描
        </el-button>
      </template>
    </PageHeader>

    <!-- 筛选区 -->
    <section class="filter-card" aria-label="报修工单筛选">
      <div class="filter-grid">
        <div class="filter-field filter-field--wide">
          <label class="filter-field__label" for="repair-keyword">关键字</label>
          <el-input
            id="repair-keyword"
            v-model="filters.keyword"
            placeholder="工单号 / 标题 / 业主 / 房号"
            clearable
            :prefix-icon="Search"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="repair-status">状态</label>
          <el-select
            id="repair-status"
            v-model="filters.status"
            placeholder="全部状态"
            clearable
            @change="handleSearch"
          >
            <el-option
              v-for="item in statusOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="repair-urgency">紧急度</label>
          <el-select
            id="repair-urgency"
            v-model="filters.urgency"
            placeholder="全部紧急度"
            clearable
            @change="handleSearch"
          >
            <el-option
              v-for="item in urgencyOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="repair-community">小区</label>
          <el-select
            id="repair-community"
            v-model="filters.communityId"
            placeholder="全部小区"
            clearable
            filterable
            :loading="communitiesLoading"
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
        <div class="filter-field filter-field--check">
          <span class="filter-field__label">时效筛选</span>
          <div class="check-wrap">
            <el-checkbox v-model="filters.overdueOnly" @change="handleSearch">仅看超时</el-checkbox>
          </div>
        </div>
        <div class="filter-actions">
          <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
          <el-button :icon="RefreshLeft" @click="handleReset">重置</el-button>
        </div>
      </div>
    </section>

    <!-- 本页概览 -->
    <div class="stat-strip" aria-label="当前列表概览">
      <span class="stat-chip"><span>筛选结果</span><b>{{ total }}</b><span>条</span></span>
      <span class="stat-chip"><span>本页待受理</span><b>{{ pendingOnPage }}</b></span>
      <span class="stat-chip stat-chip--warn"><span>本页超时</span><b>{{ overdueOnPage }}</b></span>
      <span class="stat-chip stat-chip--danger"><span>本页已升级</span><b>{{ escalatedOnPage }}</b></span>
    </div>

    <el-alert
      v-if="slaResult"
      class="sla-result"
      type="success"
      show-icon
      :title="`最近一次 SLA 扫描：发送提醒 ${slaResult.reminded} 条，升级督办 ${slaResult.escalated} 条`"
      :description="`扫描时间：${formatDateTime(slaResult.scannedAt, 'YYYY-MM-DD HH:mm:ss')}，列表已刷新。`"
      @close="slaResult = null"
    />

    <!-- 列表 -->
    <section class="table-card" aria-label="报修工单列表">
      <header class="table-card__head">
        <div>
          <h2 class="table-card__title">工单列表</h2>
          <p class="table-card__sub">共 {{ total }} 条工单，按创建时间倒序；管理端仅可执行受理、维修与督办操作。</p>
        </div>
        <span class="table-card__meta">
          <template v-if="lastUpdatedAt">更新于 {{ formatClock(lastUpdatedAt) }}</template>
        </span>
      </header>

      <el-alert
        v-if="errorMessage"
        class="inline-alert"
        type="error"
        show-icon
        :closable="false"
        :title="`工单加载失败：${errorMessage}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadList">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="loading"
        element-loading-text="正在加载工单…"
        :data="rows"
        row-key="id"
        stripe
        class="data-table"
      >
        <el-table-column label="工单号" min-width="158" fixed="left">
          <template #default="{ row }">
            <el-button link type="primary" class="order-link" @click="openDetail(row)">
              {{ row.orderNo }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column label="标题" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="cell-strong">{{ row.title }}</span>
          </template>
        </el-table-column>
        <el-table-column label="小区 / 楼栋 / 房号" min-width="148">
          <template #default="{ row }">
            <div class="cell-main">{{ row.communityName }}</div>
            <div class="cell-sub">{{ row.buildingName || '—' }} · {{ row.roomNo || '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="业主" min-width="100">
          <template #default="{ row }">
            <div class="cell-main">{{ row.ownerName || '—' }}</div>
            <div v-if="row.ownerPhone" class="cell-sub">{{ maskPhone(row.ownerPhone) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="分类" min-width="92" show-overflow-tooltip>
          <template #default="{ row }">{{ row.category }}</template>
        </el-table-column>
        <el-table-column label="紧急度" min-width="80">
          <template #default="{ row }">
            <StatusTag type="repairUrgency" :value="row.urgency" :fallback="row.urgencyLabel" />
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="100">
          <template #default="{ row }">
            <StatusTag type="repairStatus" :value="row.status" :fallback="row.statusLabel" />
          </template>
        </el-table-column>
        <el-table-column label="维修人" min-width="92" show-overflow-tooltip>
          <template #default="{ row }">{{ row.workerName || '—' }}</template>
        </el-table-column>
        <el-table-column label="是否超时 / 升级" min-width="118">
          <template #default="{ row }">
            <div class="tag-stack">
              <el-tag v-if="row.overdue" type="danger" size="small" effect="light" round>已超时</el-tag>
              <el-tag v-if="row.escalated" type="warning" size="small" effect="light" round>已升级</el-tag>
              <span v-if="!row.overdue && !row.escalated" class="cell-muted">—</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="136">
          <template #default="{ row }">
            <div class="cell-main">{{ formatDateTime(row.createdAt, 'YYYY-MM-DD') }}</div>
            <div class="cell-sub">{{ formatDateTime(row.createdAt, 'HH:mm') }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="228" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" size="small" :icon="View" @click="openDetail(row)">
                详情
              </el-button>
              <el-button
                v-if="row.status === 'PENDING'"
                link
                type="primary"
                size="small"
                @click="openAccept(row)"
              >
                接单派工
              </el-button>
              <el-button
                v-else-if="row.status === 'ASSIGNED' || row.status === 'REWORK'"
                link
                type="primary"
                size="small"
                :loading="rowActionLoading === row.id"
                @click="handleStart(row)"
              >
                开始维修
              </el-button>
              <el-button
                v-else-if="row.status === 'PROCESSING'"
                link
                type="primary"
                size="small"
                @click="openComplete(row)"
              >
                提交完工
              </el-button>
              <el-button
                v-if="auth.isAdmin && isActiveStatus(row.status) && !row.escalated"
                link
                type="warning"
                size="small"
                @click="openEscalate(row)"
              >
                升级督办
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="errorMessage ? '工单加载失败' : '暂无符合条件的报修工单'"
            :hint="errorMessage ? '请点击上方重新加载，或稍后重试。' : '可调整状态、紧急度、小区或关键字后重新查询。'"
          />
        </template>
      </el-table>

      <div v-if="total > 0" class="pager">
        <span class="pager__total">共 {{ total }} 条 · 第 {{ page }} / {{ Math.max(1, Math.ceil(total / size)) }} 页</span>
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

    <!-- 详情抽屉 -->
    <el-drawer
      v-model="detailVisible"
      class="repair-drawer"
      size="720px"
      :with-header="true"
      @closed="handleDetailClosed"
    >
      <template #header>
        <div class="drawer-head">
          <p class="drawer-head__eyebrow">
            报修工单
            <template v-if="detail"> · {{ detail.orderNo }}</template>
          </p>
          <h2 class="drawer-head__title">{{ detail?.title || '工单详情' }}</h2>
          <div v-if="detail" class="drawer-head__tags">
            <StatusTag type="repairStatus" :value="detail.status" :fallback="detail.statusLabel" />
            <StatusTag type="repairUrgency" :value="detail.urgency" :fallback="detail.urgencyLabel" />
            <el-tag v-if="detail.overdue" type="danger" size="small" effect="light" round>已超时</el-tag>
            <el-tag v-if="detail.escalated" type="warning" size="small" effect="light" round>已升级督办</el-tag>
          </div>
        </div>
      </template>

      <div
        v-loading="detailLoading"
        element-loading-text="正在加载工单详情…"
        class="drawer-body"
      >
        <el-alert
          v-if="detailError"
          type="error"
          show-icon
          :closable="false"
          :title="`详情加载失败：${detailError}`"
          class="detail-alert"
        >
          <el-button size="small" :icon="Refresh" @click="reloadDetail">重新加载</el-button>
        </el-alert>

        <template v-if="detail">
          <el-alert
            v-if="detail.overdue"
            type="warning"
            show-icon
            :closable="false"
            class="detail-alert"
            title="该工单已超过 SLA 时限"
            :description="`提醒次数 ${detail.reminderCount ?? 0} 次；请优先跟进处理，或由管理员升级督办。`"
          />
          <el-alert
            v-if="detail.escalated"
            type="error"
            show-icon
            :closable="false"
            class="detail-alert"
            title="该工单已升级督办"
            :description="`升级时间：${formatDateTime(detail.escalatedAt, 'YYYY-MM-DD HH:mm')} · 升级层级：${detail.escalationLevel ?? 1}`"
          />

          <section class="detail-section">
            <h3 class="detail-section__title">工单信息</h3>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="工单号">{{ detail.orderNo }}</el-descriptions-item>
              <el-descriptions-item label="报修分类">{{ detail.category }}</el-descriptions-item>
              <el-descriptions-item label="小区">{{ detail.communityName }}</el-descriptions-item>
              <el-descriptions-item label="楼栋 / 房号">
                {{ detail.buildingName || '—' }} · {{ detail.roomNo || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="业主">
                {{ detail.ownerName || '—' }}
                <span v-if="detail.ownerPhone" class="desc-sub">（{{ detail.ownerPhone }}）</span>
              </el-descriptions-item>
              <el-descriptions-item label="联系人">
                {{ detail.contactName || '—' }}
                <span v-if="detail.contactPhone" class="desc-sub">（{{ detail.contactPhone }}）</span>
              </el-descriptions-item>
              <el-descriptions-item label="创建时间">
                {{ formatDateTime(detail.createdAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
              <el-descriptions-item label="更新时间">
                {{ formatDateTime(detail.updatedAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
              <el-descriptions-item label="报修描述" :span="2">
                <p class="detail-text">{{ detail.description }}</p>
              </el-descriptions-item>
              <el-descriptions-item v-if="detail.reworkCount" label="退回重办" :span="2">
                重办 {{ detail.reworkCount }} 次
                <span v-if="detail.reworkReason" class="desc-sub">，最近退回原因：{{ detail.reworkReason }}</span>
              </el-descriptions-item>
            </el-descriptions>
          </section>

          <section v-if="detail.images.length" class="detail-section">
            <h3 class="detail-section__title">报修照片（{{ detail.images.length }}）</h3>
            <div class="detail-media">
              <el-image
                v-for="(image, index) in detail.images"
                :key="`${image}-${index}`"
                :src="image"
                :preview-src-list="detail.images"
                :initial-index="index"
                fit="cover"
                preview-teleported
                lazy
              >
                <template #error>
                  <div class="image-error">图片加载失败</div>
                </template>
              </el-image>
            </div>
          </section>

          <section class="detail-section">
            <h3 class="detail-section__title">SLA 时限与提醒升级</h3>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="接单截止">
                {{ formatDateTime(detail.acceptDeadline, 'YYYY-MM-DD HH:mm') }}
              </el-descriptions-item>
              <el-descriptions-item label="维修截止">
                {{ formatDateTime(detail.processDeadline, 'YYYY-MM-DD HH:mm') }}
              </el-descriptions-item>
              <el-descriptions-item label="超时提醒">
                {{ detail.reminderCount ?? 0 }} 次
              </el-descriptions-item>
              <el-descriptions-item label="是否超时">
                <el-tag v-if="detail.overdue" type="danger" size="small" round>已超时</el-tag>
                <el-tag v-else type="success" size="small" round>未超时</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="升级督办">
                <template v-if="detail.escalated">
                  <el-tag type="warning" size="small" round>已升级</el-tag>
                  <span class="desc-sub">层级 {{ detail.escalationLevel ?? 1 }}</span>
                </template>
                <span v-else>未升级</span>
              </el-descriptions-item>
              <el-descriptions-item label="升级时间">
                {{ formatDateTime(detail.escalatedAt, 'YYYY-MM-DD HH:mm') }}
              </el-descriptions-item>
            </el-descriptions>
          </section>

          <section class="detail-section">
            <h3 class="detail-section__title">维修处理</h3>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="受理人">{{ detail.acceptorName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="维修人">{{ detail.workerName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="派工时间">
                {{ formatDateTime(detail.assignedAt, 'YYYY-MM-DD HH:mm') }}
              </el-descriptions-item>
              <el-descriptions-item label="受理时间">
                {{ formatDateTime(detail.acceptedAt, 'YYYY-MM-DD HH:mm') }}
              </el-descriptions-item>
              <el-descriptions-item label="开始维修">
                {{ formatDateTime(detail.startedAt, 'YYYY-MM-DD HH:mm') }}
              </el-descriptions-item>
              <el-descriptions-item label="完工时间">
                {{ formatDateTime(detail.completedAt, 'YYYY-MM-DD HH:mm') }}
              </el-descriptions-item>
              <el-descriptions-item label="维修结果" :span="2">
                <p v-if="detail.repairResult" class="detail-text">{{ detail.repairResult }}</p>
                <span v-else class="cell-muted">维修人尚未提交维修结果</span>
              </el-descriptions-item>
            </el-descriptions>
            <div v-if="detail.completeImages?.length" class="detail-media detail-media--inner">
              <el-image
                v-for="(image, index) in detail.completeImages"
                :key="`complete-${image}-${index}`"
                :src="image"
                :preview-src-list="detail.completeImages"
                :initial-index="index"
                fit="cover"
                preview-teleported
                lazy
              >
                <template #error>
                  <div class="image-error">图片加载失败</div>
                </template>
              </el-image>
            </div>
          </section>

          <section class="detail-section">
            <h3 class="detail-section__title">业主评价</h3>
            <div v-if="detail.evaluationScore || detail.evaluatedAt" class="evaluation-box">
              <div class="evaluation-head">
                <el-rate
                  :model-value="detail.evaluationScore ?? 0"
                  disabled
                  show-score
                  score-template="{value} 分"
                />
                <span class="evaluation-time">
                  {{ formatDateTime(detail.evaluatedAt, 'YYYY-MM-DD HH:mm') }}
                </span>
              </div>
              <p v-if="detail.evaluationComment" class="detail-text">
                {{ detail.evaluationComment }}
              </p>
              <p v-else class="cell-muted">业主未填写评价内容</p>
            </div>
            <div v-else class="evaluation-empty">
              <span class="cell-muted">
                {{ detail.status === 'PENDING_CONFIRM' ? '业主尚未确认完成，暂未评价。' : '业主尚未提交服务评价。' }}
              </span>
              <span v-if="detail.confirmedAt" class="desc-sub">确认时间：{{ formatDateTime(detail.confirmedAt, 'YYYY-MM-DD HH:mm') }}</span>
            </div>
          </section>

          <section class="detail-section">
            <h3 class="detail-section__title">服务时间线</h3>
            <div v-if="sortedEvents.length" class="timeline-card">
              <el-timeline>
                <el-timeline-item
                  v-for="event in sortedEvents"
                  :key="event.id"
                  :timestamp="formatDateTime(event.createdAt, 'YYYY-MM-DD HH:mm:ss')"
                  placement="top"
                  :type="eventTone(event.eventType)"
                >
                  <div class="event-head">
                    <el-tag
                      :type="getStatusMeta('repairEvent', event.eventType)?.type ?? 'info'"
                      size="small"
                      effect="light"
                      round
                    >
                      {{ getStatusLabel('repairEvent', event.eventType, event.eventType) }}
                    </el-tag>
                    <span class="event-operator">{{ operatorText(event.operatorName, event.operatorRole) }}</span>
                  </div>
                  <p class="event-desc">{{ event.description || '—' }}</p>
                </el-timeline-item>
              </el-timeline>
            </div>
            <PageEmpty
              v-else
              :image-size="64"
              description="暂无流转记录"
              hint="工单的受理、派工、维修、评价等节点会记录在此处。"
            />
          </section>
        </template>

        <div v-else-if="!detailLoading && !detailError" class="detail-empty">
          <PageEmpty description="暂无工单详情" />
        </div>
      </div>

      <template #footer>
        <div class="drawer-footer">
          <el-button @click="detailVisible = false">关闭</el-button>
          <el-button
            v-if="detail && canEscalateDetail"
            type="warning"
            plain
            :icon="Timer"
            @click="openEscalate(detail)"
          >
            升级督办
          </el-button>
          <el-button
            v-if="detail && canAcceptDetail"
            type="primary"
            @click="openAccept(detail)"
          >
            接单派工
          </el-button>
          <el-button
            v-if="detail && canStartDetail"
            type="primary"
            :loading="rowActionLoading === detail.id"
            @click="handleStart(detail)"
          >
            开始维修
          </el-button>
          <el-button
            v-if="detail && canCompleteDetail"
            type="primary"
            @click="openComplete(detail)"
          >
            提交完工
          </el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 接单派工 -->
    <el-dialog
      v-model="acceptVisible"
      :title="`接单派工 · ${acceptTarget?.orderNo ?? ''}`"
      width="520px"
      :close-on-click-modal="false"
      @closed="resetAccept"
    >
      <el-alert
        v-if="acceptError"
        :title="acceptError"
        type="error"
        :closable="false"
        show-icon
        class="dialog-error"
      />
      <el-form
        ref="acceptFormRef"
        :model="acceptForm"
        :rules="acceptRules"
        label-position="top"
        @submit.prevent="submitAccept"
      >
        <el-form-item label="维修人姓名（选填）" prop="workerName">
          <el-input
            v-model="acceptForm.workerName"
            placeholder="留空则默认为当前操作人姓名"
            maxlength="50"
            show-word-limit
            clearable
          />
        </el-form-item>
        <p class="form-hint">
          接单后工单进入「已派工」，并开始计算维修处理时限；业主将收到受理通知。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="acceptVisible = false">取消</el-button>
        <el-button type="primary" :loading="acceptLoading" @click="submitAccept">确认接单派工</el-button>
      </template>
    </el-dialog>

    <!-- 提交完工 -->
    <el-dialog
      v-model="completeVisible"
      :title="`提交完工 · ${completeTarget?.orderNo ?? ''}`"
      width="540px"
      :close-on-click-modal="false"
      @closed="resetComplete"
    >
      <el-alert
        v-if="completeError"
        :title="completeError"
        type="error"
        :closable="false"
        show-icon
        class="dialog-error"
      />
      <el-form
        ref="completeFormRef"
        :model="completeForm"
        :rules="completeRules"
        label-position="top"
        @submit.prevent="submitComplete"
      >
        <el-form-item label="维修结果" prop="repairResult">
          <el-input
            v-model="completeForm.repairResult"
            type="textarea"
            :rows="5"
            placeholder="请填写维修过程、更换配件与处理结果，便于业主确认。"
            maxlength="2000"
            show-word-limit
          />
        </el-form-item>
        <p class="form-hint">提交后工单进入「待业主确认」，由业主在小程序确认完成、评价或退回重办。</p>
      </el-form>
      <template #footer>
        <el-button @click="completeVisible = false">取消</el-button>
        <el-button type="primary" :loading="completeLoading" @click="submitComplete">提交完工</el-button>
      </template>
    </el-dialog>

    <!-- ADMIN 升级督办 -->
    <el-dialog
      v-model="escalateVisible"
      :title="`升级督办 · ${escalateTarget?.orderNo ?? ''}`"
      width="520px"
      :close-on-click-modal="false"
      @closed="resetEscalate"
    >
      <el-alert
        v-if="escalateError"
        :title="escalateError"
        type="error"
        :closable="false"
        show-icon
        class="dialog-error"
      />
      <el-form
        ref="escalateFormRef"
        :model="escalateForm"
        :rules="escalateRules"
        label-position="top"
        @submit.prevent="submitEscalate"
      >
        <el-form-item label="升级原因（选填）" prop="reason">
          <el-input
            v-model="escalateForm.reason"
            type="textarea"
            :rows="4"
            placeholder="例如：业主多次催办，请优先安排处理。"
            maxlength="500"
            show-word-limit
          />
        </el-form-item>
        <p class="form-hint">
          升级后工单将标记为「已升级督办」，并向物业工作人员与业主发送通知。仅活跃且尚未升级的工单可升级。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="escalateVisible = false">取消</el-button>
        <el-button type="primary" :loading="escalateLoading" @click="submitEscalate">确认升级</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.ops-page {
  min-width: 0;
}

/* 筛选区 */
.filter-card {
  padding: 16px 18px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.filter-grid {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px 14px;
}

.filter-field {
  display: flex;
  flex: 1 1 156px;
  flex-direction: column;
  gap: 6px;
  min-width: 146px;
  max-width: 205px;
}

.filter-field--wide {
  flex: 1.6 1 240px;
  max-width: 320px;
}

.filter-field--check {
  flex: 0 0 auto;
  min-width: 112px;
  max-width: none;
}

.filter-field__label {
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.filter-field :deep(.el-select),
.filter-field :deep(.el-input) {
  width: 100%;
}

.check-wrap {
  display: flex;
  align-items: center;
  height: 32px;
}

.filter-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.stat-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.stat-chip {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 5px 12px;
  border: 1px solid var(--c-border-light);
  border-radius: var(--radius-pill);
  background: var(--c-surface-soft);
  color: var(--c-text-secondary);
  font-size: 12px;
}

.stat-chip b {
  color: var(--c-text);
  font-size: 14px;
  font-variant-numeric: tabular-nums;
}

.stat-chip--warn b {
  color: var(--c-warning);
}

.stat-chip--danger b {
  color: var(--c-danger);
}

.sla-result {
  margin-top: 12px;
  border-radius: var(--radius-md);
}

/* 列表卡片 */
.table-card {
  margin-top: 14px;
  overflow: hidden;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.table-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 6px 16px;
  padding: 16px 18px 12px;
}

.table-card__title {
  margin: 0;
  color: var(--c-text);
  font-size: 15px;
  font-weight: 650;
}

.table-card__sub {
  margin: 5px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.6;
}

.table-card__meta {
  color: var(--c-text-muted);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.inline-alert {
  width: calc(100% - 32px);
  margin: 0 16px 12px;
}

.data-table {
  width: 100%;
}

.order-link {
  padding: 0;
  font-family: var(--font-mono);
  font-size: 12.5px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.cell-main {
  color: var(--c-text);
  font-size: 13px;
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.cell-strong {
  color: var(--c-text);
  font-weight: 550;
}

.cell-sub {
  margin-top: 3px;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.cell-muted {
  color: var(--c-text-muted);
  font-size: 12px;
}

.tag-stack {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.row-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0 4px;
}

.row-actions .el-button {
  margin-left: 0;
  padding: 4px 2px;
  font-size: 12px;
}

.pager {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 14px;
  padding: 12px 18px 16px;
}

.pager__total {
  margin-right: auto;
  color: var(--c-text-muted);
  font-size: 12px;
}

/* 详情抽屉 */
:global(.repair-drawer) {
  max-width: 94vw;
}

.drawer-head {
  min-width: 0;
  padding-right: 8px;
}

.drawer-head__eyebrow {
  margin: 0 0 4px;
  color: var(--c-brand-600);
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.drawer-head__title {
  margin: 0;
  color: var(--c-text);
  font-size: 19px;
  font-weight: 700;
  line-height: 1.35;
  word-break: break-word;
}

.drawer-head__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 9px;
}

.drawer-body {
  min-height: 220px;
  padding: 2px 4px 12px;
}

.detail-alert {
  margin-bottom: 14px;
  border-radius: var(--radius-md);
}

.detail-section {
  margin-bottom: 22px;
}

.detail-section__title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 10px;
  color: var(--c-text);
  font-size: 13px;
  font-weight: 650;
}

.detail-section__title::before {
  width: 3px;
  height: 14px;
  border-radius: 2px;
  background: var(--c-brand-400);
  content: '';
}

.detail-text {
  margin: 0;
  color: var(--c-text-secondary);
  font-size: 13px;
  line-height: 1.75;
  white-space: pre-wrap;
  word-break: break-word;
}

.desc-sub {
  margin-left: 4px;
  color: var(--c-text-muted);
  font-size: 12px;
}

.detail-media {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(112px, 1fr));
  gap: 10px;
}

.detail-media--inner {
  margin-top: 10px;
}

.detail-media :deep(.el-image) {
  width: 100%;
  aspect-ratio: 4 / 3;
  overflow: hidden;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-sm);
  background: var(--c-surface-soft);
}

.image-error {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  color: var(--c-text-muted);
  font-size: 12px;
}

.evaluation-box {
  padding: 12px 14px;
  border: 1px solid var(--c-border-light);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
}

.evaluation-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
}

.evaluation-time {
  color: var(--c-text-muted);
  font-size: 11.5px;
}

.evaluation-empty {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 10px;
  padding: 10px 12px;
  border: 1px dashed var(--c-border-strong);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
  font-size: 12.5px;
}

.timeline-card {
  padding: 14px 14px 4px;
  border: 1px solid var(--c-border-light);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
}

.timeline-card :deep(.el-timeline) {
  padding-left: 4px;
}

.event-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
}

.event-operator {
  color: var(--c-text-secondary);
  font-size: 12px;
}

.event-desc {
  margin: 5px 0 0;
  color: var(--c-text-secondary);
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.detail-empty {
  padding: 40px 0;
}

.drawer-footer {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

/* 对话框 */
.dialog-error {
  margin-bottom: 12px;
  border-radius: var(--radius-sm);
}

.form-hint {
  margin: 2px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.7;
}
</style>
