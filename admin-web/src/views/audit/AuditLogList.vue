<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { CopyDocument, Refresh, RefreshLeft, Search, View } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import StatusTag from '@/components/StatusTag.vue'
import { auditApi } from '@/api/audit'
import { isApiError } from '@/api/http'
import type { AuditLogQuery, AuditLogVO } from '@/types/audit'
import { AUDIT_RESULT_OPTIONS, ROLE_LABELS } from '@/utils/labels'
import { formatClock, formatDateTime } from '@/utils/format'

/* -------------------------------------------------------------------------- */
/* 筛选与列表                                                                  */
/* -------------------------------------------------------------------------- */

const filters = reactive({
  keyword: '',
  action: '',
  resourceType: '',
  result: '',
})

const dateRange = ref<string[] | null>(null)

const actions = ref<string[]>([])
const actionsLoading = ref(false)

const page = ref(1)
const size = ref(10)
const total = ref(0)
const rows = ref<AuditLogVO[]>([])
const loading = ref(false)
const errorMessage = ref('')
const lastUpdatedAt = ref<Date | null>(null)
let listSeq = 0

const successOnPage = computed(() => rows.value.filter((row) => row.result === 'SUCCESS').length)
const failureOnPage = computed(() => rows.value.filter((row) => row.result === 'FAILURE').length)

function buildQuery(): AuditLogQuery {
  const query: AuditLogQuery = { page: page.value, size: size.value }
  if (filters.keyword.trim()) query.keyword = filters.keyword.trim()
  if (filters.action) query.action = filters.action
  if (filters.resourceType.trim()) query.resourceType = filters.resourceType.trim()
  if (filters.result) query.result = filters.result
  if (dateRange.value && dateRange.value.length === 2) {
    query.startDate = dateRange.value[0]
    query.endDate = dateRange.value[1]
  }
  return query
}

async function loadList(): Promise<void> {
  const seq = ++listSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await auditApi.list(buildQuery(), { silent: true })
    if (seq !== listSeq) return
    rows.value = result.list ?? []
    total.value = result.total ?? 0
    if (result.page) page.value = result.page
    lastUpdatedAt.value = new Date()
  } catch (error) {
    if (seq !== listSeq) return
    errorMessage.value = isApiError(error) ? error.message : '操作日志加载失败，请稍后重试'
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

async function loadActions(): Promise<void> {
  actionsLoading.value = true
  try {
    const list = await auditApi.actions({ silent: true })
    actions.value = Array.isArray(list) ? list : []
  } catch {
    // 动作下拉加载失败不阻塞日志查询（仍可手输关键字）
  } finally {
    actionsLoading.value = false
  }
}

function handleSearch(): void {
  page.value = 1
  void loadList()
}

function handleReset(): void {
  filters.keyword = ''
  filters.action = ''
  filters.resourceType = ''
  filters.result = ''
  dateRange.value = null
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
  if (!actions.value.length) void loadActions()
  void loadList()
}

/* -------------------------------------------------------------------------- */
/* 展示辅助                                                                    */
/* -------------------------------------------------------------------------- */

function roleText(role: string | null | undefined): string {
  if (!role) return '—'
  // 审计 userRole 可能是多角色逗号串（如 "ADMIN,STAFF"）；逐一映射为中文后用 / 连接
  return role
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean)
    .map((item) => {
      if (item === 'ANONYMOUS') return '匿名访问'
      if (item === 'SYSTEM') return '系统'
      return ROLE_LABELS[item] ?? item
    })
    .join(' / ')
}

function operatorMain(row: AuditLogVO): string {
  return row.operatorName || row.username || '匿名访问'
}

function operatorSub(row: AuditLogVO): string {
  if (row.username && row.username !== row.operatorName) return `@${row.username}`
  return ''
}

function methodTone(method: string | null): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  switch ((method || '').toUpperCase()) {
    case 'GET':
      return 'info'
    case 'POST':
      return 'primary'
    case 'PUT':
    case 'PATCH':
      return 'warning'
    case 'DELETE':
      return 'danger'
    default:
      return 'info'
  }
}

/* -------------------------------------------------------------------------- */
/* 详情抽屉（完整字段 + detail JSON）                                          */
/* -------------------------------------------------------------------------- */

const detailVisible = ref(false)
const detail = ref<AuditLogVO | null>(null)

const prettyDetail = computed(() => {
  const raw = detail.value?.detail
  if (!raw || !raw.trim()) return '（无请求详情）'
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
})

function openDetail(row: AuditLogVO): void {
  detail.value = row
  detailVisible.value = true
}

function handleDetailClosed(): void {
  detail.value = null
}

async function copyDetail(): Promise<void> {
  const raw = detail.value?.detail
  if (!raw) {
    ElMessage.info('该日志没有可复制的操作详情')
    return
  }
  try {
    await navigator.clipboard.writeText(prettyDetail.value)
    ElMessage.success('操作详情已复制')
  } catch {
    ElMessage.warning('复制失败，请手动选择文本复制')
  }
}

onMounted(() => {
  void loadActions()
  void loadList()
})
</script>

<template>
  <div class="audit-page">
    <PageHeader
      eyebrow="系统管理"
      title="操作日志"
      description="关键业务操作自动审计、敏感字段脱敏、仅管理员可查。按时间倒序记录操作者、动作、请求与结果，只读不可修改。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
      </template>
    </PageHeader>

    <el-alert
      class="audit-note"
      type="info"
      :closable="false"
      show-icon
      title="关键业务操作自动审计、敏感字段脱敏、仅管理员可查"
      description="报修、诉求、账单、基金、公告、用户等关键写操作由后端审计切面自动记录；密码、Token、Secret 等敏感字段已脱敏。本页面仅支持查询与查看，不提供编辑或删除。"
    />

    <!-- 筛选 -->
    <section class="audit-filter-card" aria-label="操作日志筛选">
      <div class="audit-filter-grid">
        <div class="audit-field audit-field--wide">
          <label class="audit-field__label" for="audit-keyword">关键字</label>
          <el-input
            id="audit-keyword"
            v-model="filters.keyword"
            placeholder="摘要 / 用户名 / 操作者 / 资源ID"
            clearable
            :prefix-icon="Search"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </div>
        <div class="audit-field">
          <label class="audit-field__label" for="audit-action">动作</label>
          <el-select
            id="audit-action"
            v-model="filters.action"
            placeholder="全部动作"
            clearable
            filterable
            :loading="actionsLoading"
            @change="handleSearch"
          >
            <el-option v-for="item in actions" :key="item" :label="item" :value="item" />
          </el-select>
        </div>
        <div class="audit-field">
          <label class="audit-field__label" for="audit-resource-type">资源类型</label>
          <el-input
            id="audit-resource-type"
            v-model="filters.resourceType"
            placeholder="如：报修工单"
            clearable
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </div>
        <div class="audit-field audit-field--narrow">
          <label class="audit-field__label" for="audit-result">结果</label>
          <el-select
            id="audit-result"
            v-model="filters.result"
            placeholder="全部结果"
            clearable
            @change="handleSearch"
          >
            <el-option
              v-for="item in AUDIT_RESULT_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="audit-field audit-field--date">
          <label class="audit-field__label" for="audit-date-range">操作日期</label>
          <el-date-picker
            id="audit-date-range"
            v-model="dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            :editable="false"
            unlink-panels
            @change="handleSearch"
          />
        </div>
        <div class="audit-actions">
          <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
          <el-button :icon="RefreshLeft" @click="handleReset">重置</el-button>
        </div>
      </div>
    </section>

    <div class="audit-stats" aria-label="当前列表概览">
      <span class="audit-stat"><span>筛选结果</span><b>{{ total }}</b><span>条</span></span>
      <span class="audit-stat audit-stat--ok"><span>本页成功</span><b>{{ successOnPage }}</b></span>
      <span class="audit-stat audit-stat--danger"><span>本页失败</span><b>{{ failureOnPage }}</b></span>
      <span class="audit-stat"><span>仅管理员可查</span><b>ADMIN</b></span>
    </div>

    <!-- 列表 -->
    <section class="audit-table-card" aria-label="操作日志列表">
      <header class="audit-table-head">
        <div>
          <h2 class="audit-table-title">审计日志</h2>
          <p class="audit-table-sub">
            共 {{ total }} 条 · 按操作时间倒序；日期筛选按 yyyy-MM-dd 传给后端（按操作时间过滤）。
          </p>
        </div>
        <span class="audit-table-meta">
          <template v-if="lastUpdatedAt">更新于 {{ formatClock(lastUpdatedAt) }}</template>
        </span>
      </header>

      <el-alert
        v-if="errorMessage"
        class="audit-inline-alert"
        type="error"
        show-icon
        :closable="false"
        :title="`操作日志加载失败：${errorMessage}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadList">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="loading"
        element-loading-text="正在加载操作日志…"
        :data="rows"
        row-key="id"
        stripe
        class="audit-table"
      >
        <el-table-column label="时间" min-width="150" fixed="left">
          <template #default="{ row }">
            <div class="audit-cell-main">{{ formatDateTime(row.createdAt, 'YYYY-MM-DD') }}</div>
            <div class="audit-cell-sub">{{ formatDateTime(row.createdAt, 'HH:mm:ss') }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作者" min-width="116">
          <template #default="{ row }">
            <div class="audit-cell-main">{{ operatorMain(row) }}</div>
            <div v-if="operatorSub(row)" class="audit-cell-sub">{{ operatorSub(row) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="角色" min-width="132" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="row.userRole ? '' : 'audit-cell-muted'">{{ roleText(row.userRole) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="动作" min-width="136" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="audit-cell-strong">{{ row.action }}</span>
          </template>
        </el-table-column>
        <el-table-column label="资源类型 / ID" min-width="130">
          <template #default="{ row }">
            <div class="audit-cell-main">{{ row.resourceType || '—' }}</div>
            <div v-if="row.resourceId" class="audit-cell-sub">#{{ row.resourceId }}</div>
          </template>
        </el-table-column>
        <el-table-column label="摘要" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="row.summary ? '' : 'audit-cell-muted'">{{ row.summary || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="结果" min-width="82">
          <template #default="{ row }">
            <StatusTag type="auditResult" :value="row.result" />
          </template>
        </el-table-column>
        <el-table-column label="IP" min-width="116">
          <template #default="{ row }">
            <span class="audit-mono">{{ row.ip || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="方法 / 路径" min-width="216">
          <template #default="{ row }">
            <div class="audit-method-row">
              <el-tag v-if="row.method" :type="methodTone(row.method)" size="small" effect="plain">
                {{ row.method }}
              </el-tag>
              <span class="audit-path" :title="row.path || ''">{{ row.path || '—' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作详情" min-width="100" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" :icon="View" @click="openDetail(row)">
              查看详情
            </el-button>
          </template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="errorMessage ? '操作日志加载失败' : '暂无符合条件的操作日志'"
            :hint="errorMessage ? '请点击上方重新加载，或稍后重试。' : '可调整关键字、动作、资源类型、结果或日期范围后重新查询。'"
          />
        </template>
      </el-table>

      <div v-if="total > 0" class="audit-pager">
        <span class="audit-pager__total">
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

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" class="audit-drawer" size="720px" @closed="handleDetailClosed">
      <template #header>
        <div class="audit-drawer-head">
          <p class="audit-drawer-eyebrow">操作审计 · #{{ detail?.id ?? '' }}</p>
          <h2 class="audit-drawer-title">{{ detail?.action || '操作详情' }}</h2>
          <div v-if="detail" class="audit-drawer-tags">
            <StatusTag type="auditResult" :value="detail.result" />
            <el-tag type="info" size="small" effect="plain" round>{{ roleText(detail.userRole) }}</el-tag>
            <el-tag v-if="detail.method" type="info" size="small" effect="plain" round>
              {{ detail.method }}
            </el-tag>
          </div>
        </div>
      </template>

      <template v-if="detail">
        <div class="audit-detail-body">
          <el-alert
            v-if="detail.result === 'FAILURE'"
            type="error"
            show-icon
            :closable="false"
            class="audit-detail-alert"
            title="本次操作执行失败"
            :description="detail.summary || '请结合请求详情与后端日志进一步排查失败原因。'"
          />

          <section class="audit-detail-section">
            <h3 class="audit-detail-title">基础信息</h3>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="日志 ID">#{{ detail.id }}</el-descriptions-item>
              <el-descriptions-item label="操作时间">
                {{ formatDateTime(detail.createdAt, 'YYYY-MM-DD HH:mm:ss') }}
              </el-descriptions-item>
              <el-descriptions-item label="操作者">
                {{ detail.operatorName || detail.username || '匿名访问' }}
                <span v-if="operatorSub(detail)" class="audit-desc-sub">{{ operatorSub(detail) }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="用户 ID">
                {{ detail.userId ?? '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="角色">{{ roleText(detail.userRole) }}</el-descriptions-item>
              <el-descriptions-item label="执行结果">
                <StatusTag type="auditResult" :value="detail.result" />
              </el-descriptions-item>
              <el-descriptions-item label="动作">{{ detail.action }}</el-descriptions-item>
              <el-descriptions-item label="资源类型">{{ detail.resourceType || '—' }}</el-descriptions-item>
              <el-descriptions-item label="资源 ID">{{ detail.resourceId || '—' }}</el-descriptions-item>
              <el-descriptions-item label="IP 地址">
                <span class="audit-mono">{{ detail.ip || '—' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="摘要" :span="2">
                <span class="audit-detail-text">{{ detail.summary || '—' }}</span>
              </el-descriptions-item>
            </el-descriptions>
          </section>

          <section class="audit-detail-section">
            <h3 class="audit-detail-title">请求信息</h3>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="请求方法">
                <el-tag v-if="detail.method" :type="methodTone(detail.method)" size="small" effect="plain">
                  {{ detail.method }}
                </el-tag>
                <span v-else>—</span>
              </el-descriptions-item>
              <el-descriptions-item label="请求路径">
                <span class="audit-mono audit-break">{{ detail.path || '—' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="User-Agent" :span="2">
                <span class="audit-break audit-detail-text">{{ detail.userAgent || '—' }}</span>
              </el-descriptions-item>
            </el-descriptions>
          </section>

          <section class="audit-detail-section">
            <div class="audit-detail-title-row">
              <h3 class="audit-detail-title">操作详情（detail JSON）</h3>
              <el-button
                v-if="detail.detail"
                link
                type="primary"
                size="small"
                :icon="CopyDocument"
                @click="copyDetail"
              >
                复制 JSON
              </el-button>
            </div>
            <p class="audit-json-hint">
              detail 为后端审计切面记录的请求参数快照，敏感字段已脱敏；已尝试 JSON.parse 后格式化，解析失败时展示原始文本。
            </p>
            <pre v-if="detail.detail" class="audit-json">{{ prettyDetail }}</pre>
            <div v-else class="audit-json-empty">该条日志没有记录请求详情（detail 为空）。</div>
          </section>
        </div>
      </template>

      <template #footer>
        <div class="audit-drawer-footer">
          <el-button @click="detailVisible = false">关闭</el-button>
          <el-button v-if="detail?.detail" type="primary" plain :icon="CopyDocument" @click="copyDetail">
            复制 JSON
          </el-button>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.audit-page {
  min-width: 0;
}

.audit-note {
  margin-bottom: 14px;
  border-radius: var(--radius-md);
}

/* 筛选 */
.audit-filter-card {
  padding: 16px 18px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.audit-filter-grid {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px 14px;
}

.audit-field {
  display: flex;
  flex: 1 1 150px;
  flex-direction: column;
  gap: 6px;
  min-width: 140px;
  max-width: 200px;
}

.audit-field--wide {
  flex: 1.6 1 230px;
  max-width: 310px;
}

.audit-field--narrow {
  flex: 0 1 130px;
  min-width: 120px;
}

.audit-field--date {
  flex: 0 1 280px;
  min-width: 260px;
  max-width: 290px;
}

.audit-field__label {
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
}

.audit-field :deep(.el-select),
.audit-field :deep(.el-input),
.audit-field :deep(.el-date-editor) {
  width: 100%;
}

.audit-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.audit-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.audit-stat {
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

.audit-stat b {
  color: var(--c-text);
  font-size: 14px;
  font-variant-numeric: tabular-nums;
}

.audit-stat--ok b {
  color: var(--c-success);
}

.audit-stat--danger b {
  color: var(--c-danger);
}

/* 列表 */
.audit-table-card {
  margin-top: 14px;
  overflow: hidden;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.audit-table-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 6px 16px;
  padding: 16px 18px 12px;
}

.audit-table-title {
  margin: 0;
  color: var(--c-text);
  font-size: 15px;
  font-weight: 650;
}

.audit-table-sub {
  margin: 5px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.6;
}

.audit-table-meta {
  color: var(--c-text-muted);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.audit-inline-alert {
  width: calc(100% - 32px);
  margin: 0 16px 12px;
}

.audit-table {
  width: 100%;
}

.audit-cell-main {
  color: var(--c-text);
  font-size: 13px;
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.audit-cell-strong {
  color: var(--c-text);
  font-weight: 600;
}

.audit-cell-sub {
  margin-top: 3px;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.audit-cell-muted {
  color: var(--c-text-muted);
  font-size: 12px;
}

.audit-mono {
  color: var(--c-text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
}

.audit-method-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.audit-method-row .el-tag {
  flex: none;
  font-family: var(--font-mono);
  font-size: 10.5px;
}

.audit-path {
  min-width: 0;
  overflow: hidden;
  color: var(--c-text-secondary);
  font-family: var(--font-mono);
  font-size: 11.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.audit-pager {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 14px;
  padding: 12px 18px 16px;
}

.audit-pager__total {
  margin-right: auto;
  color: var(--c-text-muted);
  font-size: 12px;
}

/* 详情抽屉 */
.audit-drawer :global(.el-drawer) {
  max-width: 94vw;
}

:global(.audit-drawer) {
  max-width: 94vw;
}

.audit-drawer-head {
  min-width: 0;
  padding-right: 8px;
}

.audit-drawer-eyebrow {
  margin: 0 0 4px;
  color: var(--c-brand-600);
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.audit-drawer-title {
  margin: 0;
  color: var(--c-text);
  font-size: 19px;
  font-weight: 700;
  line-height: 1.35;
  word-break: break-word;
}

.audit-drawer-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 9px;
}

.audit-detail-body {
  padding: 2px 4px 12px;
}

.audit-detail-alert {
  margin-bottom: 14px;
  border-radius: var(--radius-md);
}

.audit-detail-section {
  margin-bottom: 22px;
}

.audit-detail-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 6px;
}

.audit-detail-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 10px;
  color: var(--c-text);
  font-size: 13px;
  font-weight: 650;
}

.audit-detail-title-row .audit-detail-title {
  margin-bottom: 0;
}

.audit-detail-title::before {
  width: 3px;
  height: 14px;
  border-radius: 2px;
  background: var(--c-brand-400);
  content: '';
}

.audit-detail-text {
  color: var(--c-text-secondary);
  font-size: 13px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.audit-desc-sub {
  margin-left: 4px;
  color: var(--c-text-muted);
  font-size: 12px;
}

.audit-break {
  word-break: break-all;
  white-space: normal;
}

.audit-json-hint {
  margin: 0 0 8px;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.65;
}

.audit-json {
  max-height: 420px;
  margin: 0;
  overflow: auto;
  padding: 14px 16px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-md);
  background: #0f231d;
  color: #d9f1e7;
  font-family: var(--font-mono);
  font-size: 12px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
  tab-size: 2;
}

.audit-json-empty {
  padding: 14px 16px;
  border: 1px dashed var(--c-border-strong);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
  color: var(--c-text-muted);
  font-size: 12.5px;
}

.audit-drawer-footer {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

@media (max-width: 900px) {
  .audit-field--date {
    flex: 1 1 100%;
    max-width: none;
  }
}
</style>
