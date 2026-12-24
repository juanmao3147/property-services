<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Delete,
  EditPen,
  House,
  InfoFilled,
  Plus,
  Refresh,
  RefreshLeft,
  Search,
} from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import { communityApi } from '@/api/community'
import { isApiError } from '@/api/http'
import type { BuildingPayload, BuildingQuery, BuildingVO, CommunityVO } from '@/types/community'
import { formatDateTime, formatNumber } from '@/utils/format'

/* -------------------------------------------------------------------------- */
/* 状态                                                                        */
/* -------------------------------------------------------------------------- */

interface BuildingFilter {
  communityId?: number
  keyword: string
}

interface BuildingForm {
  communityId?: number
  code: string
  name: string
  floors: number
  totalUnits: number
}

function emptyFilter(): BuildingFilter {
  return { communityId: undefined, keyword: '' }
}

function emptyForm(): BuildingForm {
  return { communityId: undefined, code: '', name: '', floors: 1, totalUnits: 0 }
}

const filters = reactive<BuildingFilter>(emptyFilter())
const page = ref(1)
const size = ref(10)
const buildings = ref<BuildingVO[]>([])
const loading = ref(false)
const errorText = ref('')

const communities = ref<CommunityVO[]>([])
const communitiesLoading = ref(false)
const communityError = ref('')

let requestSeq = 0

function errorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

function optionalNumber(value: unknown): number | undefined {
  if (value === null || value === undefined || value === '') return undefined
  const numeric = Number(value)
  return Number.isFinite(numeric) ? numeric : undefined
}

/* -------------------------------------------------------------------------- */
/* 列表（后端筛选 + 前端分页）                                                  */
/* -------------------------------------------------------------------------- */

function buildQuery(): BuildingQuery {
  const query: BuildingQuery = {}
  const communityId = optionalNumber(filters.communityId)
  if (communityId !== undefined) query.communityId = communityId
  const keyword = filters.keyword.trim()
  if (keyword) query.keyword = keyword
  return query
}

async function fetchBuildings(): Promise<void> {
  const seq = ++requestSeq
  loading.value = true
  errorText.value = ''
  try {
    const data = await communityApi.listBuildings(buildQuery(), { silent: true })
    if (seq !== requestSeq) return
    buildings.value = data
    const lastPage = Math.max(1, Math.ceil(data.length / size.value))
    if (page.value > lastPage) page.value = lastPage
  } catch (error) {
    if (seq !== requestSeq) return
    errorText.value = errorMessage(error, '楼栋列表加载失败，请稍后重试')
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

const total = computed(() => buildings.value.length)
const totalPages = computed(() => Math.max(1, Math.ceil(total.value / size.value)))
const pagedBuildings = computed(() => {
  const start = (page.value - 1) * size.value
  return buildings.value.slice(start, start + size.value)
})
const totalUnits = computed(() =>
  buildings.value.reduce((sum, item) => sum + Number(item.totalUnits ?? 0), 0),
)
const totalRoomCount = computed(() =>
  buildings.value.reduce((sum, item) => sum + Number(item.roomCount ?? 0), 0),
)

const hasActiveFilters = computed(
  () => optionalNumber(filters.communityId) !== undefined || filters.keyword.trim() !== '',
)

function applyFilters(): void {
  page.value = 1
  void fetchBuildings()
}

function resetFilters(): void {
  Object.assign(filters, emptyFilter())
  page.value = 1
  void fetchBuildings()
}

function handlePageChange(nextPage: number): void {
  if (nextPage === page.value) return
  page.value = nextPage
}

function handleSizeChange(nextSize: number): void {
  if (nextSize === size.value) return
  size.value = nextSize
  page.value = 1
}

function reload(): void {
  void Promise.all([loadCommunities(), fetchBuildings()])
}

const emptyDescription = computed(() => {
  if (errorText.value) return '楼栋列表暂时无法加载'
  return hasActiveFilters.value ? '没有符合条件的楼栋' : '暂无楼栋'
})

const emptyHint = computed(() => {
  if (errorText.value) return '请检查网络或后端服务后点击「重试」。'
  if (hasActiveFilters.value) return '可调整筛选条件，或点击「重置」查看全部楼栋。'
  return '点击右上角「新增楼栋」，为小区建立第一栋楼。'
})

/* -------------------------------------------------------------------------- */
/* 新建 / 编辑                                                                 */
/* -------------------------------------------------------------------------- */

const dialogVisible = ref(false)
const editing = ref<BuildingVO | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive<BuildingForm>(emptyForm())

const isEdit = computed(() => editing.value !== null)
const dialogTitle = computed(() => (isEdit.value ? '编辑楼栋' : '新增楼栋'))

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

function integerRule(message: string, min: number) {
  return (_rule: unknown, value: unknown, callback: RuleCallback): void => {
    const numeric = typeof value === 'number' ? value : Number(value)
    if (value === null || value === undefined || value === '' || !Number.isFinite(numeric)) {
      callback(new Error(message))
      return
    }
    if (!Number.isInteger(numeric) || numeric < min) {
      callback(new Error(message))
      return
    }
    callback()
  }
}

const formRules: FormRules<BuildingForm> = {
  communityId: [{ required: true, message: '请选择所属小区', trigger: 'change' }],
  code: [{ validator: requiredText('请输入楼栋编码', 32), trigger: 'blur' }],
  name: [{ validator: requiredText('请输入楼栋名称', 50), trigger: 'blur' }],
  floors: [{ validator: integerRule('楼层数必须为大于等于 1 的整数', 1), trigger: 'change' }],
  totalUnits: [{ validator: integerRule('总户数必须为大于等于 0 的整数', 0), trigger: 'change' }],
}

function clearValidation(): void {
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
  clearValidation()
}

function openEdit(row: BuildingVO): void {
  editing.value = row
  Object.assign(form, {
    communityId: row.communityId,
    code: row.code,
    name: row.name,
    floors: row.floors ?? 1,
    totalUnits: row.totalUnits ?? 0,
  })
  dialogVisible.value = true
  clearValidation()
}

function handleDialogClosed(): void {
  editing.value = null
  Object.assign(form, emptyForm())
}

async function submitForm(): Promise<void> {
  if (saving.value || !formRef.value) return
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
  const payload: BuildingPayload = {
    communityId,
    code: form.code.trim(),
    name: form.name.trim(),
    floors: Number(form.floors),
    totalUnits: Number(form.totalUnits),
  }
  saving.value = true
  try {
    if (editing.value) {
      await communityApi.updateBuilding(editing.value.id, payload, { silent: true })
      ElMessage.success('楼栋信息已更新')
    } else {
      await communityApi.createBuilding(payload, { silent: true })
      ElMessage.success('楼栋已新增')
    }
    dialogVisible.value = false
    await fetchBuildings()
  } catch (error) {
    ElMessage.error(errorMessage(error, '保存楼栋失败，请稍后重试'))
  } finally {
    saving.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 删除                                                                        */
/* -------------------------------------------------------------------------- */

const deletingId = ref<number | null>(null)

async function handleDelete(row: BuildingVO): Promise<void> {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确定删除「${row.communityName} · ${row.name}」吗？仅当楼栋下没有房屋时可删除，删除后不可恢复。`,
      '删除楼栋',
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
    await communityApi.removeBuilding(row.id, { silent: true })
    ElMessage.success('楼栋已删除')
    await fetchBuildings()
  } catch (error) {
    // 409（如：该楼栋下存在房屋，无法删除）等后端中文提示原样展示
    ElMessage.error(errorMessage(error, '删除楼栋失败，请稍后重试'))
  } finally {
    deletingId.value = null
  }
}

onMounted(() => {
  void Promise.all([loadCommunities(), fetchBuildings()])
})
</script>

<template>
  <div class="building-page">
    <PageHeader
      eyebrow="基础信息"
      title="楼栋管理"
      description="维护各小区楼栋档案，为房屋、报修与诉求提供基础归属；物业工作人员与管理员均可维护。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="reload">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新增楼栋</el-button>
      </template>
    </PageHeader>

    <p class="page-note">
      <el-icon><InfoFilled /></el-icon>
      <span>同一小区内楼栋编码与名称不可重复；楼栋下存在房屋时不可删除，可先到「房屋管理」处理后再删除。</span>
    </p>

    <!-- 筛选区 -->
    <section class="filter-bar" aria-label="楼栋筛选">
      <div class="filter-bar__main">
        <div class="filter-field">
          <label class="filter-field__label" for="building-community">小区</label>
          <el-select
            id="building-community"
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
          <label class="filter-field__label" for="building-keyword">关键字</label>
          <el-input
            id="building-keyword"
            v-model="filters.keyword"
            class="filter-control filter-control--keyword"
            placeholder="搜索楼栋名称 / 编码"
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
    <section class="panel" aria-label="楼栋列表">
      <header class="panel__head">
        <div>
          <h2 class="panel__title">
            <el-icon><House /></el-icon>
            楼栋列表
          </h2>
          <p class="panel__sub">
            共 {{ formatNumber(total) }} 栋楼 · 总户数 {{ formatNumber(totalUnits) }} 户 · 房屋
            {{ formatNumber(totalRoomCount) }} 户
            <template v-if="hasActiveFilters">（当前筛选结果）</template>
          </p>
        </div>
        <el-tag v-if="hasActiveFilters" type="info" effect="plain" round size="small">已应用筛选</el-tag>
      </header>

      <div v-if="errorText" class="load-alert" role="alert">
        <el-icon><InfoFilled /></el-icon>
        <span>楼栋列表加载失败：{{ errorText }}</span>
        <el-button link type="primary" :loading="loading" @click="fetchBuildings">重试</el-button>
      </div>

      <div class="table-wrap">
        <el-table
          v-loading="loading"
          :data="pagedBuildings"
          row-key="id"
          class="data-table"
          element-loading-text="正在加载楼栋…"
        >
          <el-table-column label="楼栋名" min-width="130">
            <template #default="{ row }">
              <span class="cell-strong">{{ row.name }}</span>
            </template>
          </el-table-column>
          <el-table-column label="编码" width="96">
            <template #default="{ row }">
              <code class="code-chip">{{ row.code }}</code>
            </template>
          </el-table-column>
          <el-table-column label="所属小区" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">{{ row.communityName || '—' }}</template>
          </el-table-column>
          <el-table-column label="层数" width="86" align="right">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatNumber(row.floors) }} 层</span>
            </template>
          </el-table-column>
          <el-table-column label="总户数" width="96" align="right">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatNumber(row.totalUnits) }} 户</span>
            </template>
          </el-table-column>
          <el-table-column label="房屋数" width="92" align="right">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatNumber(row.roomCount ?? 0) }} 户</span>
            </template>
          </el-table-column>
          <el-table-column label="创建时间" width="142">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="146" fixed="right">
            <template #default="{ row }">
              <div class="row-actions">
                <el-button link type="primary" size="small" :icon="EditPen" @click="openEdit(row)">编辑</el-button>
                <el-button
                  link
                  type="danger"
                  size="small"
                  :icon="Delete"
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
              <el-button v-if="errorText" :icon="Refresh" :loading="loading" @click="fetchBuildings">重试</el-button>
              <el-button v-else-if="hasActiveFilters" :icon="RefreshLeft" @click="resetFilters">重置筛选</el-button>
              <el-button v-else type="primary" :icon="Plus" @click="openCreate">新增楼栋</el-button>
            </PageEmpty>
          </template>
        </el-table>
      </div>

      <div v-if="total > 0" class="pagination-row">
        <span class="pagination-summary">第 {{ page }} / {{ totalPages }} 页 · 共 {{ formatNumber(total) }} 栋楼</span>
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

    <!-- 新增 / 编辑楼栋 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="680px"
      :close-on-click-modal="false"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      destroy-on-close
      @closed="handleDialogClosed"
    >
      <p class="dialog-tip">
        <el-icon><InfoFilled /></el-icon>
        <span>
          同一小区内楼栋编码与名称唯一。楼层数需 ≥ 1，总户数需 ≥ 0；编辑时更换所属小区，楼栋下房屋的小区归属将由系统同步更新。
        </span>
      </p>

      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" @submit.prevent>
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
          <el-form-item label="楼栋编码" prop="code">
            <el-input v-model="form.code" placeholder="如 B1" maxlength="32" show-word-limit clearable />
          </el-form-item>
          <el-form-item label="楼栋名称" prop="name" class="form-grid__full">
            <el-input v-model="form.name" placeholder="如 1号楼" maxlength="50" show-word-limit clearable />
          </el-form-item>
          <el-form-item label="层数" prop="floors">
            <el-input-number
              v-model="form.floors"
              class="form-control"
              :min="1"
              :precision="0"
              controls-position="right"
              placeholder="请输入楼层数"
            />
            <p class="field-hint">必须为 ≥ 1 的整数。</p>
          </el-form-item>
          <el-form-item label="总户数" prop="totalUnits">
            <el-input-number
              v-model="form.totalUnits"
              class="form-control"
              :min="0"
              :precision="0"
              controls-position="right"
              placeholder="请输入总户数"
            />
            <p class="field-hint">规划总户数，必须为 ≥ 0 的整数。</p>
          </el-form-item>
        </div>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="saving" @click="dialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" :disabled="saving" @click="submitForm">
            {{ isEdit ? '保存修改' : '确认新增' }}
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.building-page {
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
  width: 188px;
}

.filter-control--keyword {
  width: 230px;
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

.cell-strong {
  color: var(--c-text);
  font-size: 13.5px;
  font-weight: 600;
}

.code-chip {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--c-surface-tint);
  color: var(--c-brand-700);
  font-family: var(--font-mono);
  font-size: 11.5px;
  letter-spacing: 0.02em;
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

/* 对话框 */
.dialog-tip {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  margin: 0 0 14px;
  padding: 9px 12px;
  border: 1px solid var(--c-brand-100);
  border-radius: 11px;
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-size: 12px;
  line-height: 1.65;
}

.dialog-tip .el-icon {
  flex: none;
  margin-top: 2px;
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

.field-hint--error {
  color: #b24a42;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.dialog-footer :deep(.el-button + .el-button) {
  margin-left: 0;
}

@media (max-width: 720px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
