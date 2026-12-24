<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { Refresh, RefreshLeft, Search, Timer, View } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusTag from '@/components/StatusTag.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import { appealApi } from '@/api/appeals'
import { isApiError } from '@/api/http'
import { communityApi } from '@/api/community'
import { useAuthStore } from '@/stores/auth'
import type { AppealQuery, AppealVO } from '@/types/appeal'
import {
  APPEAL_CATEGORY_OPTIONS,
  APPEAL_STATUS_OPTIONS,
  APPEAL_TYPE_OPTIONS,
  getStatusLabel,
  getStatusMeta,
  ROLE_LABELS,
} from '@/utils/labels'
import { formatClock, formatDateTime, maskPhone } from '@/utils/format'

const auth = useAuthStore()

/* -------------------------------------------------------------------------- */
/* 列表与筛选                                                                  */
/* -------------------------------------------------------------------------- */

const communityOptions = ref<{ id: number; name: string }[]>([])
const communitiesLoading = ref(false)

const filters = reactive({
  keyword: '',
  type: '',
  category: '',
  status: '',
  communityId: null as number | null,
})

const page = ref(1)
const size = ref(10)
const total = ref(0)
const rows = ref<AppealVO[]>([])
const loading = ref(false)
const errorMessage = ref('')
const lastUpdatedAt = ref<Date | null>(null)
let listSeq = 0

const pendingOnPage = computed(() => rows.value.filter((row) => row.status === 'PENDING').length)
const openOnPage = computed(() => rows.value.filter((row) => row.status !== 'COMPLETED').length)
const supervisedOnPage = computed(() => rows.value.filter((row) => (row.superviseCount ?? 0) > 0).length)

function buildQuery(): AppealQuery {
  const query: AppealQuery = { page: page.value, size: size.value }
  if (filters.keyword.trim()) query.keyword = filters.keyword.trim()
  if (filters.type) query.type = filters.type
  if (filters.category) query.category = filters.category
  if (filters.status) query.status = filters.status
  if (filters.communityId) query.communityId = filters.communityId
  return query
}

async function loadList(): Promise<void> {
  const seq = ++listSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await appealApi.list(buildQuery(), { silent: true })
    if (seq !== listSeq) return
    rows.value = result.list ?? []
    total.value = result.total ?? 0
    if (result.page) page.value = result.page
    lastUpdatedAt.value = new Date()
  } catch (error) {
    if (seq !== listSeq) return
    errorMessage.value = isApiError(error) ? error.message : '诉求列表加载失败，请稍后重试'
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
    // 小区下拉静默降级，不影响诉求列表主流程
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
  filters.type = ''
  filters.category = ''
  filters.status = ''
  filters.communityId = null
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
const detail = ref<AppealVO | null>(null)
const detailLoading = ref(false)
const detailError = ref('')
let detailSeq = 0

const sortedEvents = computed(() =>
  [...(detail.value?.events ?? [])].sort((a, b) => String(a.createdAt).localeCompare(String(b.createdAt))),
)
const sortedSupervisions = computed(() =>
  [...(detail.value?.supervisions ?? [])].sort((a, b) =>
    String(a.createdAt).localeCompare(String(b.createdAt)),
  ),
)

const canAcceptDetail = computed(() => detail.value?.status === 'PENDING')
const canProcessDetail = computed(() => detail.value?.status === 'ACCEPTED')
const canReplyDetail = computed(() => detail.value?.status === 'PROCESSING')
const canCompleteDetail = computed(() => detail.value?.status === 'REPLIED')
const canSuperviseDetail = computed(
  () => auth.isAdmin && !!detail.value && detail.value.status !== 'COMPLETED',
)

function openDetail(row: Pick<AppealVO, 'id'>): void {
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
    const data = await appealApi.detail(id, { silent: true })
    if (seq !== detailSeq) return
    detail.value = data
  } catch (error) {
    if (seq !== detailSeq) return
    detailError.value = isApiError(error) ? error.message : '诉求详情加载失败，请稍后重试'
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

async function reloadAfterMutation(targetId: number): Promise<void> {
  await loadList()
  if (detailVisible.value && detail.value?.id === targetId) {
    await loadDetail(targetId)
  }
}

function eventTone(eventType: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  return getStatusMeta('appealEvent', eventType)?.type ?? 'info'
}

function roleText(role: string | null | undefined): string {
  if (!role) return ''
  if (role === 'SYSTEM') return '系统'
  if (role === 'ANONYMOUS') return '匿名'
  return ROLE_LABELS[role] ?? role
}

function operatorText(name: string | null | undefined, role?: string | null): string {
  const label = roleText(role)
  const safeName = name || (role === 'SYSTEM' ? '系统' : '未知操作人')
  return label ? `${safeName}（${label}）` : safeName
}

function actionErrorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

/* -------------------------------------------------------------------------- */
/* 状态流转（受理 / 开始处理 / 办结）                                          */
/* -------------------------------------------------------------------------- */

const rowActionLoading = ref<number | null>(null)

async function handleAccept(row: AppealVO): Promise<void> {
  if (rowActionLoading.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认为诉求 ${row.appealNo} 受理？受理后处理人将记录为当前操作账号。`,
      '受理诉求',
      { type: 'warning', confirmButtonText: '确认受理', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  rowActionLoading.value = row.id
  try {
    await appealApi.accept(row.id, { silent: true })
    ElMessage.success('诉求已受理')
    await reloadAfterMutation(row.id)
  } catch (error) {
    ElMessage.error(actionErrorMessage(error, '受理失败，请稍后重试'))
    await reloadAfterMutation(row.id)
  } finally {
    rowActionLoading.value = null
  }
}

async function handleProcess(row: AppealVO): Promise<void> {
  if (rowActionLoading.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认为诉求 ${row.appealNo} 开始处理？该诉求将进入「处理中」状态。`,
      '开始处理',
      { type: 'warning', confirmButtonText: '开始处理', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  rowActionLoading.value = row.id
  try {
    await appealApi.process(row.id, { silent: true })
    ElMessage.success('已开始处理诉求')
    await reloadAfterMutation(row.id)
  } catch (error) {
    ElMessage.error(actionErrorMessage(error, '开始处理失败，请稍后重试'))
    await reloadAfterMutation(row.id)
  } finally {
    rowActionLoading.value = null
  }
}

async function handleComplete(row: AppealVO): Promise<void> {
  if (rowActionLoading.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认将诉求 ${row.appealNo} 标记为「已办结」？请确认已向业主反馈处理结果并做好沟通。`,
      '办结诉求',
      { type: 'warning', confirmButtonText: '确认办结', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  rowActionLoading.value = row.id
  try {
    await appealApi.complete(row.id, { silent: true })
    ElMessage.success('诉求已办结')
    await reloadAfterMutation(row.id)
  } catch (error) {
    ElMessage.error(actionErrorMessage(error, '办结失败，请稍后重试'))
    await reloadAfterMutation(row.id)
  } finally {
    rowActionLoading.value = null
  }
}

/* -------------------------------------------------------------------------- */
/* 反馈处理结果对话框                                                          */
/* -------------------------------------------------------------------------- */

const replyVisible = ref(false)
const replyTarget = ref<AppealVO | null>(null)
const replyFormRef = ref<FormInstance>()
const replyLoading = ref(false)
const replyError = ref('')
const replyForm = reactive({ result: '' })
const replyRules: FormRules = {
  result: [
    { required: true, whitespace: true, message: '请填写处理结果', trigger: 'blur' },
    { max: 1000, message: '处理结果不能超过 1000 个字符', trigger: 'blur' },
  ],
}

function openReply(row: Pick<AppealVO, 'id' | 'appealNo'>): void {
  replyTarget.value = row as AppealVO
  replyForm.result = ''
  replyError.value = ''
  replyVisible.value = true
}

function resetReply(): void {
  replyTarget.value = null
  replyForm.result = ''
  replyError.value = ''
  replyFormRef.value?.clearValidate()
}

async function submitReply(): Promise<void> {
  if (!replyTarget.value || replyLoading.value) return
  if (replyFormRef.value) {
    try {
      await replyFormRef.value.validate()
    } catch {
      return
    }
  }
  const targetId = replyTarget.value.id
  replyLoading.value = true
  replyError.value = ''
  try {
    await appealApi.reply(targetId, { result: replyForm.result.trim() }, { silent: true })
    replyVisible.value = false
    ElMessage.success('处理结果已反馈，等待业主确认办结')
    await reloadAfterMutation(targetId)
  } catch (error) {
    replyError.value = actionErrorMessage(error, '反馈处理结果失败，请稍后重试')
  } finally {
    replyLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* ADMIN 督办                                                                  */
/* -------------------------------------------------------------------------- */

const superviseVisible = ref(false)
const superviseTarget = ref<AppealVO | null>(null)
const superviseFormRef = ref<FormInstance>()
const superviseLoading = ref(false)
const superviseError = ref('')
const superviseForm = reactive({ reason: '' })
const superviseRules: FormRules = {
  reason: [{ max: 500, message: '督办原因不能超过 500 个字符', trigger: 'blur' }],
}

function openSupervise(row: Pick<AppealVO, 'id' | 'appealNo'>): void {
  superviseTarget.value = row as AppealVO
  superviseForm.reason = ''
  superviseError.value = ''
  superviseVisible.value = true
}

function resetSupervise(): void {
  superviseTarget.value = null
  superviseForm.reason = ''
  superviseError.value = ''
  superviseFormRef.value?.clearValidate()
}

async function submitSupervise(): Promise<void> {
  if (!superviseTarget.value || superviseLoading.value) return
  if (superviseFormRef.value) {
    try {
      await superviseFormRef.value.validate()
    } catch {
      return
    }
  }
  const targetId = superviseTarget.value.id
  superviseLoading.value = true
  superviseError.value = ''
  try {
    await appealApi.supervise(targetId, { reason: superviseForm.reason }, { silent: true })
    superviseVisible.value = false
    ElMessage.success('督办已发起')
    await reloadAfterMutation(targetId)
  } catch (error) {
    superviseError.value = actionErrorMessage(error, '督办失败，请稍后重试')
  } finally {
    superviseLoading.value = false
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
      title="诉求投诉"
      description="受理业主的便民诉求与投诉，跟进处理进度、反馈结果并跟踪督办记录。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
      </template>
    </PageHeader>

    <!-- 筛选区 -->
    <section class="filter-card" aria-label="诉求投诉筛选">
      <div class="filter-grid">
        <div class="filter-field filter-field--wide">
          <label class="filter-field__label" for="appeal-keyword">关键字</label>
          <el-input
            id="appeal-keyword"
            v-model="filters.keyword"
            placeholder="编号 / 标题 / 业主"
            clearable
            :prefix-icon="Search"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="appeal-type">类型</label>
          <el-select
            id="appeal-type"
            v-model="filters.type"
            placeholder="全部类型"
            clearable
            @change="handleSearch"
          >
            <el-option
              v-for="item in APPEAL_TYPE_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="appeal-category">分类</label>
          <el-select
            id="appeal-category"
            v-model="filters.category"
            placeholder="全部分类"
            clearable
            @change="handleSearch"
          >
            <el-option
              v-for="item in APPEAL_CATEGORY_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="appeal-status">状态</label>
          <el-select
            id="appeal-status"
            v-model="filters.status"
            placeholder="全部状态"
            clearable
            @change="handleSearch"
          >
            <el-option
              v-for="item in APPEAL_STATUS_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="appeal-community">小区</label>
          <el-select
            id="appeal-community"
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
        <div class="filter-actions">
          <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
          <el-button :icon="RefreshLeft" @click="handleReset">重置</el-button>
        </div>
      </div>
    </section>

    <div class="stat-strip" aria-label="当前列表概览">
      <span class="stat-chip"><span>筛选结果</span><b>{{ total }}</b><span>条</span></span>
      <span class="stat-chip"><span>本页待受理</span><b>{{ pendingOnPage }}</b></span>
      <span class="stat-chip stat-chip--warn"><span>本页未办结</span><b>{{ openOnPage }}</b></span>
      <span class="stat-chip stat-chip--danger"><span>本页有督办</span><b>{{ supervisedOnPage }}</b></span>
    </div>

    <!-- 列表 -->
    <section class="table-card" aria-label="诉求投诉列表">
      <header class="table-card__head">
        <div>
          <h2 class="table-card__title">诉求列表</h2>
          <p class="table-card__sub">共 {{ total }} 条诉求 / 投诉，按创建时间倒序；受理、处理、反馈与办结由物业端操作。</p>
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
        :title="`诉求加载失败：${errorMessage}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadList">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="loading"
        element-loading-text="正在加载诉求…"
        :data="rows"
        row-key="id"
        stripe
        class="data-table"
      >
        <el-table-column label="编号" min-width="158" fixed="left">
          <template #default="{ row }">
            <el-button link type="primary" class="order-link" @click="openDetail(row)">
              {{ row.appealNo }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column label="类型" min-width="92">
          <template #default="{ row }">
            <StatusTag type="appealType" :value="row.type" :fallback="row.typeLabel" />
          </template>
        </el-table-column>
        <el-table-column label="分类" min-width="92" show-overflow-tooltip>
          <template #default="{ row }">{{ row.category || '—' }}</template>
        </el-table-column>
        <el-table-column label="标题" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="cell-strong">{{ row.title }}</span>
          </template>
        </el-table-column>
        <el-table-column label="业主" min-width="100">
          <template #default="{ row }">
            <div class="cell-main">{{ row.ownerName || '—' }}</div>
            <div v-if="row.ownerPhone" class="cell-sub">{{ maskPhone(row.ownerPhone) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="小区 / 房号" min-width="146">
          <template #default="{ row }">
            <div class="cell-main">{{ row.communityName }}</div>
            <div class="cell-sub">{{ row.buildingName || '—' }} · {{ row.roomNo || '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="108">
          <template #default="{ row }">
            <StatusTag type="appealStatus" :value="row.status" :fallback="row.statusLabel" />
          </template>
        </el-table-column>
        <el-table-column label="处理人" min-width="88" show-overflow-tooltip>
          <template #default="{ row }">{{ row.handlerName || '—' }}</template>
        </el-table-column>
        <el-table-column label="督办次数" min-width="88" align="center">
          <template #default="{ row }">
            <span :class="['supervise-count', { 'is-supervised': (row.superviseCount ?? 0) > 0 }]">
              {{ row.superviseCount ?? 0 }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="136">
          <template #default="{ row }">
            <div class="cell-main">{{ formatDateTime(row.createdAt, 'YYYY-MM-DD') }}</div>
            <div class="cell-sub">{{ formatDateTime(row.createdAt, 'HH:mm') }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="240" fixed="right">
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
                :loading="rowActionLoading === row.id"
                @click="handleAccept(row)"
              >
                受理
              </el-button>
              <el-button
                v-else-if="row.status === 'ACCEPTED'"
                link
                type="primary"
                size="small"
                :loading="rowActionLoading === row.id"
                @click="handleProcess(row)"
              >
                开始处理
              </el-button>
              <el-button
                v-else-if="row.status === 'PROCESSING'"
                link
                type="primary"
                size="small"
                @click="openReply(row)"
              >
                反馈处理结果
              </el-button>
              <el-button
                v-else-if="row.status === 'REPLIED'"
                link
                type="primary"
                size="small"
                :loading="rowActionLoading === row.id"
                @click="handleComplete(row)"
              >
                办结
              </el-button>
              <el-button
                v-if="auth.isAdmin && row.status !== 'COMPLETED'"
                link
                type="warning"
                size="small"
                @click="openSupervise(row)"
              >
                督办
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="errorMessage ? '诉求加载失败' : '暂无符合条件的诉求 / 投诉'"
            :hint="errorMessage ? '请点击上方重新加载，或稍后重试。' : '可调整类型、分类、状态、小区或关键字后重新查询。'"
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
      class="appeal-drawer"
      size="720px"
      @closed="handleDetailClosed"
    >
      <template #header>
        <div class="drawer-head">
          <p class="drawer-head__eyebrow">
            诉求投诉
            <template v-if="detail"> · {{ detail.appealNo }}</template>
          </p>
          <h2 class="drawer-head__title">{{ detail?.title || '诉求详情' }}</h2>
          <div v-if="detail" class="drawer-head__tags">
            <StatusTag type="appealType" :value="detail.type" :fallback="detail.typeLabel" />
            <StatusTag type="appealStatus" :value="detail.status" :fallback="detail.statusLabel" />
            <el-tag v-if="(detail.superviseCount ?? 0) > 0" type="warning" size="small" effect="light" round>
              已督办 {{ detail.superviseCount }} 次
            </el-tag>
          </div>
        </div>
      </template>

      <div v-loading="detailLoading" element-loading-text="正在加载诉求详情…" class="drawer-body">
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
            v-if="(detail.superviseCount ?? 0) > 0"
            type="warning"
            show-icon
            :closable="false"
            class="detail-alert"
            :title="`该诉求已被督办 ${detail.superviseCount} 次`"
            :description="`最近督办时间：${formatDateTime(detail.lastSupervisedAt, 'YYYY-MM-DD HH:mm')}，请优先跟进处理并按要求反馈结果。`"
          />

          <section class="detail-section">
            <h3 class="detail-section__title">诉求信息</h3>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="诉求编号">{{ detail.appealNo }}</el-descriptions-item>
              <el-descriptions-item label="诉求类型">
                {{ getStatusLabel('appealType', detail.type, detail.typeLabel || detail.type) }}
              </el-descriptions-item>
              <el-descriptions-item label="诉求分类">{{ detail.category || '—' }}</el-descriptions-item>
              <el-descriptions-item label="当前状态">
                {{ getStatusLabel('appealStatus', detail.status, detail.statusLabel || detail.status) }}
              </el-descriptions-item>
              <el-descriptions-item label="小区">{{ detail.communityName }}</el-descriptions-item>
              <el-descriptions-item label="楼栋 / 房号">
                {{ detail.buildingName || '—' }} · {{ detail.roomNo || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="业主">
                {{ detail.ownerName || '—' }}
                <span v-if="detail.ownerPhone" class="desc-sub">（{{ detail.ownerPhone }}）</span>
              </el-descriptions-item>
              <el-descriptions-item label="联系电话">
                {{ detail.contactPhone || detail.ownerPhone || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="处理人">{{ detail.handlerName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="督办次数">
                {{ detail.superviseCount ?? 0 }} 次
                <span v-if="detail.lastSupervisedAt" class="desc-sub">
                  （最近 {{ formatDateTime(detail.lastSupervisedAt, 'MM-DD HH:mm') }}）
                </span>
              </el-descriptions-item>
              <el-descriptions-item label="创建时间">
                {{ formatDateTime(detail.createdAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
              <el-descriptions-item label="更新时间">
                {{ formatDateTime(detail.updatedAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
              <el-descriptions-item label="诉求内容" :span="2">
                <p class="detail-text">{{ detail.content }}</p>
              </el-descriptions-item>
            </el-descriptions>
          </section>

          <section class="detail-section">
            <h3 class="detail-section__title">处理结果</h3>
            <div v-if="detail.result || detail.repliedAt" class="result-box">
              <p class="detail-text">{{ detail.result || '—' }}</p>
              <div class="result-meta">
                <span v-if="detail.handlerName">处理人：{{ detail.handlerName }}</span>
                <span v-if="detail.repliedAt">反馈时间：{{ formatDateTime(detail.repliedAt, 'YYYY-MM-DD HH:mm') }}</span>
                <span v-if="detail.completedAt">办结时间：{{ formatDateTime(detail.completedAt, 'YYYY-MM-DD HH:mm') }}</span>
              </div>
            </div>
            <div v-else class="empty-box">
              <span>尚未反馈处理结果。</span>
              <span v-if="detail.status === 'PENDING'" class="desc-sub">请先受理该诉求。</span>
              <span v-else-if="detail.status === 'ACCEPTED'" class="desc-sub">请开始处理后，再反馈处理结果。</span>
              <span v-else-if="detail.status === 'PROCESSING'" class="desc-sub">请在处理完成后填写处理结果并反馈。</span>
            </div>
          </section>

          <section class="detail-section">
            <h3 class="detail-section__title">督办记录（{{ sortedSupervisions.length }}）</h3>
            <ul v-if="sortedSupervisions.length" class="supervision-list">
              <li v-for="(item, index) in sortedSupervisions" :key="item.id" class="supervision-item">
                <span class="supervision-index">{{ index + 1 }}</span>
                <div class="supervision-body">
                  <div class="supervision-head">
                    <span class="supervision-user">{{ item.userName || '—' }}</span>
                    <span class="supervision-role">{{ roleText(item.userRole) }}</span>
                    <span class="supervision-time">{{ formatDateTime(item.createdAt, 'YYYY-MM-DD HH:mm:ss') }}</span>
                  </div>
                  <p class="supervision-reason">{{ item.reason || '未填写督办原因' }}</p>
                </div>
              </li>
            </ul>
            <PageEmpty
              v-else
              :image-size="64"
              description="暂无督办记录"
              hint="业主或管理员督办后，督办人、时间与原因会记录在此处。"
            />
          </section>

          <section class="detail-section">
            <h3 class="detail-section__title">办理时间线</h3>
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
                      :type="getStatusMeta('appealEvent', event.eventType)?.type ?? 'info'"
                      size="small"
                      effect="light"
                      round
                    >
                      {{ getStatusLabel('appealEvent', event.eventType, event.eventType) }}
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
              description="暂无办理轨迹"
              hint="受理、处理、督办、反馈与办结节点会记录在此处。"
            />
          </section>
        </template>

        <div v-else-if="!detailLoading && !detailError" class="detail-empty">
          <PageEmpty description="暂无诉求详情" />
        </div>
      </div>

      <template #footer>
        <div class="drawer-footer">
          <el-button @click="detailVisible = false">关闭</el-button>
          <el-button
            v-if="detail && canSuperviseDetail"
            type="warning"
            plain
            :icon="Timer"
            @click="openSupervise(detail)"
          >
            督办
          </el-button>
          <el-button
            v-if="detail && canAcceptDetail"
            type="primary"
            :loading="rowActionLoading === detail.id"
            @click="handleAccept(detail)"
          >
            受理
          </el-button>
          <el-button
            v-if="detail && canProcessDetail"
            type="primary"
            :loading="rowActionLoading === detail.id"
            @click="handleProcess(detail)"
          >
            开始处理
          </el-button>
          <el-button v-if="detail && canReplyDetail" type="primary" @click="openReply(detail)">
            反馈处理结果
          </el-button>
          <el-button
            v-if="detail && canCompleteDetail"
            type="primary"
            :loading="rowActionLoading === detail.id"
            @click="handleComplete(detail)"
          >
            办结
          </el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 反馈处理结果 -->
    <el-dialog
      v-model="replyVisible"
      :title="`反馈处理结果 · ${replyTarget?.appealNo ?? ''}`"
      width="540px"
      :close-on-click-modal="false"
      @closed="resetReply"
    >
      <el-alert
        v-if="replyError"
        :title="replyError"
        type="error"
        :closable="false"
        show-icon
        class="dialog-error"
      />
      <el-form
        ref="replyFormRef"
        :model="replyForm"
        :rules="replyRules"
        label-position="top"
        @submit.prevent="submitReply"
      >
        <el-form-item label="处理结果" prop="result">
          <el-input
            v-model="replyForm.result"
            type="textarea"
            :rows="5"
            placeholder="请填写处理过程与结果，业主将看到该反馈并确认办结。"
            maxlength="1000"
            show-word-limit
          />
        </el-form-item>
        <p class="form-hint">反馈后诉求进入「待确认办结」；业主确认或物业确认办结后闭环。</p>
      </el-form>
      <template #footer>
        <el-button @click="replyVisible = false">取消</el-button>
        <el-button type="primary" :loading="replyLoading" @click="submitReply">提交反馈</el-button>
      </template>
    </el-dialog>

    <!-- ADMIN 督办 -->
    <el-dialog
      v-model="superviseVisible"
      :title="`督办诉求 · ${superviseTarget?.appealNo ?? ''}`"
      width="520px"
      :close-on-click-modal="false"
      @closed="resetSupervise"
    >
      <el-alert
        v-if="superviseError"
        :title="superviseError"
        type="error"
        :closable="false"
        show-icon
        class="dialog-error"
      />
      <el-form
        ref="superviseFormRef"
        :model="superviseForm"
        :rules="superviseRules"
        label-position="top"
        @submit.prevent="submitSupervise"
      >
        <el-form-item label="督办原因（选填）" prop="reason">
          <el-input
            v-model="superviseForm.reason"
            type="textarea"
            :rows="4"
            placeholder="例如：业主多次反映，请加快处理进度。"
            maxlength="500"
            show-word-limit
          />
        </el-form-item>
        <p class="form-hint">督办仅对未办结的诉求生效，将记录督办人、时间与原因，并通知物业工作人员。</p>
      </el-form>
      <template #footer>
        <el-button @click="superviseVisible = false">取消</el-button>
        <el-button type="primary" :loading="superviseLoading" @click="submitSupervise">确认督办</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.ops-page {
  min-width: 0;
}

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
  flex: 1 1 150px;
  flex-direction: column;
  gap: 6px;
  min-width: 140px;
  max-width: 200px;
}

.filter-field--wide {
  flex: 1.6 1 230px;
  max-width: 310px;
}

.filter-field__label {
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
}

.filter-field :deep(.el-select),
.filter-field :deep(.el-input) {
  width: 100%;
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

.supervise-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 26px;
  height: 24px;
  padding: 0 7px;
  border-radius: var(--radius-pill);
  background: var(--c-surface-soft);
  color: var(--c-text-muted);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.supervise-count.is-supervised {
  background: var(--c-amber-soft);
  color: #9a6a1c;
  font-weight: 600;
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
:global(.appeal-drawer) {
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

.result-box {
  padding: 12px 14px;
  border: 1px solid var(--c-brand-100);
  border-radius: var(--radius-md);
  background: var(--c-brand-50);
}

.result-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 16px;
  margin-top: 8px;
  color: var(--c-text-muted);
  font-size: 11.5px;
}

.empty-box {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 4px;
  padding: 12px 14px;
  border: 1px dashed var(--c-border-strong);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
  color: var(--c-text-secondary);
  font-size: 12.5px;
}

.supervision-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.supervision-item {
  display: flex;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--c-border-light);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
}

.supervision-index {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--c-amber-soft);
  color: #9a6a1c;
  font-size: 11.5px;
  font-weight: 700;
}

.supervision-body {
  min-width: 0;
  flex: 1;
}

.supervision-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
}

.supervision-user {
  color: var(--c-text);
  font-size: 12.5px;
  font-weight: 600;
}

.supervision-role {
  padding: 1px 7px;
  border-radius: var(--radius-pill);
  background: var(--c-surface);
  color: var(--c-text-secondary);
  font-size: 11px;
}

.supervision-time {
  margin-left: auto;
  color: var(--c-text-muted);
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
}

.supervision-reason {
  margin: 5px 0 0;
  color: var(--c-text-secondary);
  font-size: 12.5px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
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
