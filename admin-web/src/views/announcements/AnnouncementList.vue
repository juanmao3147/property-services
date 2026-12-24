<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Bell,
  Close,
  InfoFilled,
  Plus,
  Refresh,
  RefreshLeft,
  Search,
} from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import StatusTag from '@/components/StatusTag.vue'
import { announcementApi } from '@/api/announcements'
import { communityApi } from '@/api/community'
import { isApiError } from '@/api/http'
import type {
  AnnouncementCategory,
  AnnouncementPayload,
  AnnouncementQuery,
  AnnouncementStatus,
  AnnouncementVO,
} from '@/types/announcement'
import type { CommunityVO } from '@/types/community'
import {
  ANNOUNCEMENT_CATEGORY_OPTIONS,
  ANNOUNCEMENT_STATUS_OPTIONS,
} from '@/utils/labels'
import { formatDateTime, formatNumber } from '@/utils/format'

/* -------------------------------------------------------------------------- */
/* 页面状态                                                                    */
/* -------------------------------------------------------------------------- */

interface AnnouncementFilter {
  communityId?: number
  category?: AnnouncementCategory
  status?: AnnouncementStatus
  keyword: string
}

interface AnnouncementForm {
  communityId?: number
  category: AnnouncementCategory
  title: string
  content: string
  isPinned: boolean
  status: AnnouncementStatus
}

function emptyFilter(): AnnouncementFilter {
  return { communityId: undefined, category: undefined, status: undefined, keyword: '' }
}

function emptyForm(): AnnouncementForm {
  return { communityId: undefined, category: 'NOTICE', title: '', content: '', isPinned: false, status: 'DRAFT' }
}

const filters = reactive<AnnouncementFilter>(emptyFilter())
const page = ref(1)
const size = ref(10)
const rows = ref<AnnouncementVO[]>([])
const total = ref(0)
const loading = ref(false)
const errorText = ref('')

const communities = ref<CommunityVO[]>([])
const communitiesLoading = ref(false)
const communityError = ref('')

let requestSeq = 0

/* -------------------------------------------------------------------------- */
/* 列表加载                                                                    */
/* -------------------------------------------------------------------------- */

function errorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

function optionalNumber(value: unknown): number | undefined {
  if (value === null || value === undefined || value === '') return undefined
  const numeric = Number(value)
  return Number.isFinite(numeric) ? numeric : undefined
}

function buildQuery(): AnnouncementQuery {
  const query: AnnouncementQuery = { page: page.value, size: size.value }
  const communityId = optionalNumber(filters.communityId)
  if (communityId !== undefined) query.communityId = communityId
  if (filters.category) query.category = filters.category
  if (filters.status) query.status = filters.status
  const keyword = filters.keyword.trim()
  if (keyword) query.keyword = keyword
  return query
}

async function fetchList(): Promise<void> {
  const seq = ++requestSeq
  loading.value = true
  errorText.value = ''
  try {
    const result = await announcementApi.list(buildQuery(), { silent: true })
    if (seq !== requestSeq) return
    rows.value = result.list
    total.value = result.total
    const lastPage = Math.max(1, Math.ceil(result.total / size.value))
    if (page.value > lastPage) {
      page.value = lastPage
      if (result.total > 0) {
        void fetchList()
      }
    }
  } catch (error) {
    if (seq !== requestSeq) return
    errorText.value = errorMessage(error, '公告列表加载失败，请稍后重试')
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

async function loadCommunities(): Promise<void> {
  communitiesLoading.value = true
  communityError.value = ''
  try {
    communities.value = await communityApi.list({ silent: true })
  } catch (error) {
    communityError.value = errorMessage(error, '小区选项加载失败，请稍后重试')
  } finally {
    communitiesLoading.value = false
  }
}

function applyFilters(): void {
  page.value = 1
  void fetchList()
}

function resetFilters(): void {
  Object.assign(filters, emptyFilter())
  page.value = 1
  void fetchList()
}

function handlePageChange(nextPage: number): void {
  if (nextPage === page.value) return
  page.value = nextPage
  void fetchList()
}

function handleSizeChange(nextSize: number): void {
  if (nextSize === size.value) return
  size.value = nextSize
  page.value = 1
  void fetchList()
}

const hasActiveFilters = computed(() => {
  return (
    optionalNumber(filters.communityId) !== undefined ||
    Boolean(filters.category) ||
    Boolean(filters.status) ||
    filters.keyword.trim() !== ''
  )
})

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / size.value)))

const emptyDescription = computed(() => {
  if (errorText.value) return '公告列表暂时无法加载'
  return hasActiveFilters.value ? '没有符合条件的公告' : '暂无公告'
})

const emptyHint = computed(() => {
  if (errorText.value) return '请检查网络或后端服务后点击「重试」；也可以先刷新页面。'
  if (hasActiveFilters.value) return '可调整筛选条件，或点击「重置」查看全部公告。'
  return '点击右上角「新建公告」，发布第一条小区公告或装修通知。'
})

/* -------------------------------------------------------------------------- */
/* 详情抽屉                                                                    */
/* -------------------------------------------------------------------------- */

const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detail = ref<AnnouncementVO | null>(null)
const detailId = ref<number | null>(null)

async function fetchDetail(): Promise<void> {
  const id = detailId.value
  if (id === null) return
  detailLoading.value = true
  detailError.value = ''
  try {
    const data = await announcementApi.detail(id, { silent: true })
    if (detailId.value !== id) return
    detail.value = data
    const matched = rows.value.find((item) => item.id === id)
    if (matched) matched.viewCount = data.viewCount
  } catch (error) {
    if (detailId.value !== id) return
    detailError.value = errorMessage(error, '公告详情加载失败，请稍后重试')
  } finally {
    if (detailId.value === id) detailLoading.value = false
  }
}

function openDetail(row: AnnouncementVO): void {
  detailId.value = row.id
  detail.value = row
  detailError.value = ''
  detailVisible.value = true
  void fetchDetail()
}

function handleDetailClosed(): void {
  detailId.value = null
  detail.value = null
  detailError.value = ''
}

/* -------------------------------------------------------------------------- */
/* 新建 / 编辑                                                                 */
/* -------------------------------------------------------------------------- */

const dialogVisible = ref(false)
const editing = ref<AnnouncementVO | null>(null)
const saving = ref(false)
const savingIntent = ref<AnnouncementStatus | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<AnnouncementForm>(emptyForm())

const isEdit = computed(() => editing.value !== null)
const dialogTitle = computed(() => (isEdit.value ? '编辑公告' : '新建公告'))
const editingPublished = computed(() => editing.value?.status === 'PUBLISHED')
const footerHint = computed(() => {
  if (form.status === 'DRAFT') {
    return editingPublished.value ? '当前选择：撤回为草稿（不会通知业主）' : '当前选择：草稿（保存后不通知业主）'
  }
  return editingPublished.value ? '当前选择：已发布（修改不会重复通知）' : '当前选择：已发布（保存后将通知业主）'
})

type RuleCallback = (error?: Error) => void

function requiredText(message: string, max?: number) {
  return (_rule: unknown, value: unknown, callback: RuleCallback): void => {
    const text = typeof value === 'string' ? value.trim() : ''
    if (!text) {
      callback(new Error(message))
      return
    }
    if (max !== undefined && text.length > max) {
      callback(new Error(`最多输入 ${max} 个字符`))
      return
    }
    callback()
  }
}

const formRules: FormRules<AnnouncementForm> = {
  communityId: [{ required: true, message: '请选择所属小区', trigger: 'change' }],
  category: [{ required: true, message: '请选择公告分类', trigger: 'change' }],
  title: [{ validator: requiredText('请输入公告标题', 150), trigger: 'blur' }],
  content: [{ validator: requiredText('请输入公告正文'), trigger: 'blur' }],
  status: [{ required: true, message: '请选择公告状态', trigger: 'change' }],
}

function resetFormValidation(): void {
  void nextTick(() => formRef.value?.clearValidate())
}

function defaultCommunityId(): number | undefined {
  const fromFilter = optionalNumber(filters.communityId)
  if (fromFilter !== undefined) return fromFilter
  if (communities.value.length === 1) return communities.value[0].id
  return undefined
}

function openCreate(): void {
  editing.value = null
  Object.assign(form, emptyForm(), { communityId: defaultCommunityId() })
  dialogVisible.value = true
  resetFormValidation()
}

function openEdit(row: AnnouncementVO): void {
  editing.value = row
  Object.assign(form, {
    communityId: row.communityId,
    category: row.category,
    title: row.title,
    content: row.content,
    isPinned: Boolean(row.isPinned),
    status: row.status,
  })
  dialogVisible.value = true
  resetFormValidation()
}

function handleDialogClosed(): void {
  editing.value = null
  savingIntent.value = null
  Object.assign(form, emptyForm())
}

async function submitForm(intent: AnnouncementStatus): Promise<void> {
  if (saving.value) return
  if (!formRef.value) return
  if (intent === 'DRAFT' && editingPublished.value) {
    try {
      await ElMessageBox.confirm(
        '该公告已发布。保存为草稿将撤回发布并清空发布时间，确定继续吗？',
        '撤回为草稿',
        { type: 'warning', confirmButtonText: '撤回并保存', cancelButtonText: '取消' },
      )
    } catch {
      return
    }
  }
  try {
    const valid = await formRef.value.validate()
    if (!valid) return
  } catch {
    return
  }
  const communityId = optionalNumber(form.communityId)
  if (communityId === undefined) {
    ElMessage.warning('请选择所属小区')
    return
  }

  saving.value = true
  savingIntent.value = intent
  const wasPublished = editing.value?.status === 'PUBLISHED'
  const wasEditing = editing.value !== null
  const payload: AnnouncementPayload = {
    communityId,
    category: form.category,
    title: form.title.trim(),
    content: form.content.trim(),
    isPinned: form.isPinned,
    status: intent,
  }
  try {
    if (editing.value) {
      await announcementApi.update(editing.value.id, payload, { silent: true })
    } else {
      await announcementApi.create(payload, { silent: true })
    }
    if (intent === 'DRAFT') {
      ElMessage.success(wasPublished ? '公告已撤回为草稿' : '公告已保存为草稿')
    } else if (!wasPublished) {
      ElMessage.success('公告已发布，已向小区业主发送站内通知')
    } else {
      ElMessage.success('公告已更新，已发布公告的修改不会重复通知')
    }
    dialogVisible.value = false
    if (!wasEditing) page.value = 1
    await fetchList()
  } catch (error) {
    ElMessage.error(errorMessage(error, '保存公告失败，请稍后重试'))
  } finally {
    saving.value = false
    savingIntent.value = null
  }
}

/* -------------------------------------------------------------------------- */
/* 行内操作：发布 / 删除                                                        */
/* -------------------------------------------------------------------------- */

const publishingId = ref<number | null>(null)
const deletingId = ref<number | null>(null)

async function handlePublish(row: AnnouncementVO): Promise<void> {
  if (publishingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `发布后系统将向「${row.communityName}」的业主发送站内通知，确定发布《${row.title}》吗？`,
      '发布公告',
      { type: 'info', confirmButtonText: '发布并通知', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  publishingId.value = row.id
  try {
    await announcementApi.publish(row.id, { silent: true })
    ElMessage.success('公告已发布，已向小区业主发送站内通知')
    if (detailId.value === row.id && detail.value) {
      detail.value.status = 'PUBLISHED'
      detail.value.publishedAt = detail.value.publishedAt ?? row.publishedAt ?? null
    }
    await fetchList()
  } catch (error) {
    ElMessage.error(errorMessage(error, '发布公告失败，请稍后重试'))
  } finally {
    publishingId.value = null
  }
}

async function handleDelete(row: AnnouncementVO): Promise<void> {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确定删除公告《${row.title}》吗？删除后不可恢复。`,
      '删除公告',
      {
        type: 'warning',
        confirmButtonText: '删除',
        cancelButtonText: '取消',
        confirmButtonClass: 'el-button--danger',
      },
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    await announcementApi.remove(row.id, { silent: true })
    ElMessage.success('公告已删除')
    if (detailId.value === row.id) detailVisible.value = false
    await fetchList()
  } catch (error) {
    ElMessage.error(errorMessage(error, '删除公告失败，请稍后重试'))
  } finally {
    deletingId.value = null
  }
}

/* -------------------------------------------------------------------------- */
/* 初始化                                                                      */
/* -------------------------------------------------------------------------- */

onMounted(() => {
  void Promise.all([loadCommunities(), fetchList()])
})
</script>

<template>
  <div class="announcement-page">
    <PageHeader
      eyebrow="社区资讯"
      title="公告通知"
      description="发布并管理小区公告与装修通知，跟踪发布状态与阅读触达；发布后将自动通知小区业主。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="fetchList">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建公告</el-button>
      </template>
    </PageHeader>

    <p class="page-note">
      <el-icon><InfoFilled /></el-icon>
      <span>
        列表按「置顶优先、发布时间倒序」排列。发布公告会向所属小区业主发送站内通知；已发布公告再次编辑不会重复通知，草稿可随时发布。
      </span>
    </p>

    <!-- 筛选区 -->
    <section class="filter-bar" aria-label="公告筛选">
      <div class="filter-bar__main">
        <div class="filter-field">
          <label class="filter-field__label" for="announcement-community">小区</label>
          <el-select
            id="announcement-community"
            v-model="filters.communityId"
            class="filter-control filter-control--community"
            placeholder="全部小区"
            clearable
            filterable
            :loading="communitiesLoading"
            @change="applyFilters"
          >
            <el-option v-for="item in communities" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="announcement-category">分类</label>
          <el-select
            id="announcement-category"
            v-model="filters.category"
            class="filter-control filter-control--category"
            placeholder="全部分类"
            clearable
            @change="applyFilters"
          >
            <el-option
              v-for="item in ANNOUNCEMENT_CATEGORY_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="announcement-status">状态</label>
          <el-select
            id="announcement-status"
            v-model="filters.status"
            class="filter-control filter-control--status"
            placeholder="全部状态"
            clearable
            @change="applyFilters"
          >
            <el-option
              v-for="item in ANNOUNCEMENT_STATUS_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-field filter-field--keyword">
          <label class="filter-field__label" for="announcement-keyword">关键字</label>
          <el-input
            id="announcement-keyword"
            v-model="filters.keyword"
            class="filter-control filter-control--keyword"
            placeholder="搜索标题 / 正文"
            clearable
            :prefix-icon="Search"
            @keyup.enter="applyFilters"
            @clear="applyFilters"
          />
        </div>
      </div>
      <div class="filter-actions">
        <el-button type="primary" :icon="Search" :loading="loading" @click="applyFilters">查询</el-button>
        <el-button :icon="RefreshLeft" :disabled="!hasActiveFilters" @click="resetFilters">重置</el-button>
      </div>
    </section>

    <div v-if="communityError" class="inline-alert" role="alert">
      <el-icon><InfoFilled /></el-icon>
      <span>小区筛选选项加载失败：{{ communityError }}</span>
      <el-button link type="primary" :loading="communitiesLoading" @click="loadCommunities">重试</el-button>
    </div>

    <!-- 列表 -->
    <section class="panel" aria-label="公告列表">
      <header class="panel__head">
        <div>
          <h2 class="panel__title">
            <el-icon><Bell /></el-icon>
            公告列表
          </h2>
          <p class="panel__sub">共 {{ formatNumber(total) }} 条公告，第 {{ page }} / {{ totalPages }} 页</p>
        </div>
        <div v-if="hasActiveFilters" class="panel__tags">
          <el-tag type="info" effect="plain" round size="small">已应用筛选</el-tag>
        </div>
      </header>

      <div v-if="errorText" class="load-alert" role="alert">
        <el-icon><InfoFilled /></el-icon>
        <span>公告列表加载失败：{{ errorText }}</span>
        <el-button link type="primary" :loading="loading" @click="fetchList">重试</el-button>
      </div>

      <div class="table-wrap">
        <el-table
          v-loading="loading"
          :data="rows"
          row-key="id"
          class="data-table"
          element-loading-text="正在加载公告…"
        >
          <el-table-column label="标题" min-width="200">
            <template #default="{ row }">
              <button type="button" class="title-link" :title="`查看《${row.title}》详情`" @click="openDetail(row)">
                {{ row.title }}
              </button>
            </template>
          </el-table-column>
          <el-table-column label="分类" width="100" align="center">
            <template #default="{ row }">
              <StatusTag
                type="announcementCategory"
                :value="row.category"
                :fallback="row.categoryLabel"
                size="small"
              />
            </template>
          </el-table-column>
          <el-table-column label="小区" min-width="108" show-overflow-tooltip>
            <template #default="{ row }">{{ row.communityName || '—' }}</template>
          </el-table-column>
          <el-table-column label="置顶" width="76" align="center">
            <template #default="{ row }">
              <el-tag v-if="row.isPinned" type="warning" size="small" effect="light" round>置顶</el-tag>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="88" align="center">
            <template #default="{ row }">
              <StatusTag type="announcementStatus" :value="row.status" :fallback="row.statusLabel" />
            </template>
          </el-table-column>
          <el-table-column label="发布人" width="80" show-overflow-tooltip>
            <template #default="{ row }">{{ row.publisherName || '—' }}</template>
          </el-table-column>
          <el-table-column label="浏览量" width="76" align="right">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatNumber(row.viewCount) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="发布时间" width="152">
            <template #default="{ row }">
              <span v-if="row.publishedAt" class="tabular-nums">{{ formatDateTime(row.publishedAt) }}</span>
              <span v-else class="muted">未发布</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="188" fixed="right">
            <template #default="{ row }">
              <div class="row-actions">
                <el-button link type="primary" size="small" @click="openDetail(row)">查看</el-button>
                <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
                <el-button
                  v-if="row.status === 'DRAFT'"
                  link
                  type="success"
                  size="small"
                  :loading="publishingId === row.id"
                  :disabled="publishingId !== null && publishingId !== row.id"
                  @click="handlePublish(row)"
                >
                  发布
                </el-button>
                <el-button
                  link
                  type="danger"
                  size="small"
                  :loading="deletingId === row.id"
                  :disabled="deletingId !== null && deletingId !== row.id"
                  @click="handleDelete(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>

          <template #empty>
            <PageEmpty :description="emptyDescription" :hint="emptyHint" :image-size="88">
              <el-button v-if="errorText" :icon="Refresh" :loading="loading" @click="fetchList">重试</el-button>
              <el-button v-else-if="hasActiveFilters" :icon="RefreshLeft" @click="resetFilters">重置筛选</el-button>
              <el-button v-else type="primary" :icon="Plus" @click="openCreate">新建公告</el-button>
            </PageEmpty>
          </template>
        </el-table>
      </div>

      <div v-if="total > 0" class="pagination-row">
        <span class="pagination-summary">第 {{ page }} / {{ totalPages }} 页 · 共 {{ formatNumber(total) }} 条</span>
        <el-pagination
          :current-page="page"
          :page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          background
          layout="sizes, prev, pager, next, jumper"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </section>

    <!-- 详情抽屉 -->
    <el-drawer
      v-model="detailVisible"
      size="580px"
      :with-header="false"
      destroy-on-close
      class="announcement-drawer"
      @closed="handleDetailClosed"
    >
      <div v-if="detail" class="detail" :aria-busy="detailLoading">
        <header class="detail__head">
          <div class="detail__badges">
            <StatusTag
              type="announcementCategory"
              :value="detail.category"
              :fallback="detail.categoryLabel"
            />
            <StatusTag type="announcementStatus" :value="detail.status" :fallback="detail.statusLabel" />
            <el-tag v-if="detail.isPinned" type="warning" effect="light" round size="small">置顶</el-tag>
          </div>
          <button type="button" class="detail__close" aria-label="关闭公告详情" @click="detailVisible = false">
            <el-icon><Close /></el-icon>
          </button>
        </header>

        <h2 class="detail__title">{{ detail.title }}</h2>

        <dl class="detail__meta">
          <div>
            <dt>所属小区</dt>
            <dd>{{ detail.communityName || '—' }}</dd>
          </div>
          <div>
            <dt>发布人</dt>
            <dd>{{ detail.publisherName || '—' }}</dd>
          </div>
          <div>
            <dt>发布时间</dt>
            <dd class="tabular-nums">
              {{ detail.publishedAt ? formatDateTime(detail.publishedAt) : '尚未发布' }}
            </dd>
          </div>
          <div>
            <dt>浏览量</dt>
            <dd class="tabular-nums">{{ formatNumber(detail.viewCount) }} 次</dd>
          </div>
        </dl>

        <div v-if="detailError" class="load-alert load-alert--drawer" role="alert">
          <el-icon><InfoFilled /></el-icon>
          <span>详情加载失败：{{ detailError }}</span>
          <el-button link type="primary" :loading="detailLoading" @click="fetchDetail">重试</el-button>
        </div>

        <section class="detail__content" aria-label="公告正文">
          <div v-loading="detailLoading" element-loading-text="正在加载公告详情…">
            <p class="detail__content-text">{{ detail.content }}</p>
          </div>
        </section>

        <footer class="detail__foot">
          <span class="detail__updated">
            {{ detail.updatedAt ? `最近更新：${formatDateTime(detail.updatedAt)}` : '' }}
          </span>
          <el-button @click="detailVisible = false">关闭</el-button>
        </footer>
      </div>
      <PageEmpty v-else description="公告不存在或已被删除" />
    </el-drawer>

    <!-- 新建 / 编辑对话框 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="760px"
      top="6vh"
      :close-on-click-modal="false"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      destroy-on-close
      @closed="handleDialogClosed"
    >
      <div class="form-intro">
        <el-icon><InfoFilled /></el-icon>
        <span v-if="isEdit && editingPublished">
          该公告已发布。再次编辑保存不会重复发送通知；若改为草稿并保存，将撤回发布并清空发布时间。
        </span>
        <span v-else>
          保存草稿不会通知业主；保存并发布（或草稿发布）后会向所属小区业主发送站内通知。
        </span>
      </div>

      <el-form
        ref="formRef"
        :model="form"
        :rules="formRules"
        label-position="top"
        class="announcement-form"
        @submit.prevent
      >
        <div class="form-grid">
          <el-form-item label="所属小区" prop="communityId">
            <el-select
              v-model="form.communityId"
              placeholder="请选择所属小区"
              filterable
              :loading="communitiesLoading"
              class="form-control"
            >
              <el-option v-for="item in communities" :key="item.id" :label="item.name" :value="item.id" />
            </el-select>
            <p v-if="communityError" class="field-hint field-hint--error">
              小区选项加载失败：{{ communityError }}
              <el-button link type="primary" size="small" @click="loadCommunities">重试</el-button>
            </p>
          </el-form-item>
          <el-form-item label="公告分类" prop="category">
            <el-select v-model="form.category" placeholder="请选择公告分类" class="form-control">
              <el-option
                v-for="item in ANNOUNCEMENT_CATEGORY_OPTIONS"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="公告状态" prop="status">
            <el-radio-group v-model="form.status">
              <el-radio value="DRAFT">草稿</el-radio>
              <el-radio value="PUBLISHED">已发布</el-radio>
            </el-radio-group>
            <p class="field-hint">草稿仅管理端可见；「已发布」将同步至小程序并通知业主。</p>
          </el-form-item>
          <el-form-item label="是否置顶" prop="isPinned">
            <div class="switch-line">
              <el-switch v-model="form.isPinned" active-text="置顶" inactive-text="普通" />
              <span class="field-hint field-hint--inline">置顶公告在列表中最先展示。</span>
            </div>
          </el-form-item>
          <el-form-item label="公告标题" prop="title" class="form-grid__full">
            <el-input
              v-model="form.title"
              placeholder="请输入公告标题（最多 150 个字符）"
              maxlength="150"
              show-word-limit
              clearable
            />
          </el-form-item>
          <el-form-item label="公告正文" prop="content" class="form-grid__full">
            <el-input
              v-model="form.content"
              type="textarea"
              :rows="9"
              resize="vertical"
              placeholder="请输入公告正文，支持换行；将保留换行展示于详情页。"
            />
          </el-form-item>
        </div>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <span class="dialog-footer__hint">
            {{ footerHint }}
          </span>
          <div class="dialog-footer__actions">
            <el-button :disabled="saving" @click="dialogVisible = false">取消</el-button>
            <el-button
              v-if="form.status === 'DRAFT'"
              :loading="saving && savingIntent === 'DRAFT'"
              :disabled="saving"
              @click="submitForm('DRAFT')"
            >
              {{ editingPublished ? '撤回为草稿' : '保存草稿' }}
            </el-button>
            <el-button
              type="primary"
              :loading="saving && savingIntent === 'PUBLISHED'"
              :disabled="saving"
              @click="submitForm('PUBLISHED')"
            >
              {{ isEdit && editingPublished ? '保存修改' : '保存并发布' }}
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.announcement-page {
  min-width: 0;
}

.page-note {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: -8px 0 14px;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.7;
}

.page-note .el-icon {
  flex: none;
  margin-top: 3px;
  color: var(--c-brand-500);
  font-size: 14px;
}

/* 筛选区 */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px 16px;
  padding: 14px 16px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.filter-bar__main {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 18px;
  min-width: 0;
}

.filter-field {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.filter-field__label {
  flex: none;
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.filter-control--community {
  width: 168px;
}

.filter-control--category {
  width: 132px;
}

.filter-control--status {
  width: 112px;
}

.filter-control--keyword {
  width: 216px;
}

.filter-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.inline-alert,
.load-alert {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  padding: 10px 14px;
  border: 1px solid #f2ddb7;
  border-radius: 12px;
  background: #fff9ee;
  color: #8c5f15;
  font-size: 12.5px;
  line-height: 1.6;
}

.load-alert {
  margin: 0 16px 12px;
  border-color: #f3c9c6;
  background: var(--c-rose-soft);
  color: #9a3d36;
}

.load-alert .el-button,
.inline-alert .el-button {
  margin-left: auto;
  flex: none;
  font-size: 12.5px;
}

.panel {
  margin-top: 16px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
  overflow: hidden;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 20px 12px;
}

.panel__title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  color: var(--c-text);
  font-size: 15px;
  font-weight: 600;
}

.panel__title .el-icon {
  color: var(--c-brand-500);
}

.panel__sub {
  margin: 5px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
}

.table-wrap {
  padding: 0 16px;
}

.title-link {
  display: block;
  max-width: 100%;
  padding: 0;
  border: 0;
  background: none;
  color: var(--c-text);
  font: inherit;
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.55;
  text-align: left;
  cursor: pointer;
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  transition: color var(--transition-base);
}

.title-link:hover {
  color: var(--c-brand-600);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.title-link:focus-visible {
  outline: 2px solid var(--c-brand-400);
  outline-offset: 2px;
  border-radius: 4px;
}

.muted {
  color: var(--c-text-muted);
  font-size: 12.5px;
}

.row-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0 2px;
}

.row-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.pagination-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  padding: 14px 20px 16px;
  border-top: 1px solid var(--c-border-light);
}

.pagination-summary {
  color: var(--c-text-muted);
  font-size: 12px;
}

/* 详情抽屉 */
.detail {
  display: flex;
  flex-direction: column;
  min-height: 100%;
  padding: 4px 6px 10px;
}

.detail__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.detail__badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.detail__close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  flex: none;
  border: 1px solid var(--c-border);
  border-radius: 10px;
  background: var(--c-surface);
  color: var(--c-text-secondary);
  cursor: pointer;
  transition: all var(--transition-base);
}

.detail__close:hover {
  border-color: var(--c-brand-300);
  background: var(--c-brand-50);
  color: var(--c-brand-700);
}

.detail__title {
  margin: 18px 0 0;
  color: var(--c-text);
  font-size: 22px;
  font-weight: 700;
  line-height: 1.45;
  letter-spacing: -0.01em;
  word-break: break-word;
}

.detail__meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 18px;
  margin: 18px 0 0;
  padding: 14px 16px;
  border: 1px solid var(--c-border-light);
  border-radius: 14px;
  background: var(--c-surface-soft);
}

.detail__meta dt {
  color: var(--c-text-muted);
  font-size: 11.5px;
}

.detail__meta dd {
  margin: 4px 0 0;
  color: var(--c-text);
  font-size: 13px;
  font-weight: 500;
  word-break: break-word;
}

.detail__content {
  margin-top: 18px;
  padding: 18px 20px;
  border: 1px solid var(--c-border-light);
  border-radius: 16px;
  background: #fbfdfc;
  flex: 1;
}

.detail__content-text {
  margin: 0;
  color: var(--c-text);
  font-size: 14px;
  line-height: 1.95;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
}

.load-alert--drawer {
  margin: 14px 0 0;
}

.detail__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--c-border-light);
}

.detail__updated {
  color: var(--c-text-muted);
  font-size: 11.5px;
}

/* 表单对话框 */
.form-intro {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 16px;
  padding: 10px 12px;
  border: 1px solid var(--c-brand-100);
  border-radius: 12px;
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-size: 12.5px;
  line-height: 1.65;
}

.form-intro .el-icon {
  flex: none;
  margin-top: 2px;
}

.announcement-form {
  margin-bottom: -8px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

.form-grid__full {
  grid-column: 1 / -1;
}

.form-control {
  width: 100%;
}

.field-hint {
  margin: 4px 0 0;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.6;
}

.field-hint--inline {
  margin: 0;
}

.field-hint--error {
  color: #b24a42;
}

.switch-line {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 32px;
}

.dialog-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.dialog-footer__hint {
  color: var(--c-text-muted);
  font-size: 12px;
}

.dialog-footer__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.dialog-footer__actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

@media (max-width: 900px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .detail__meta {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
