<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Delete,
  EditPen,
  HomeFilled,
  InfoFilled,
  Plus,
  Refresh,
  RefreshLeft,
  Search,
} from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import StatusTag from '@/components/StatusTag.vue'
import { communityApi } from '@/api/community'
import { userApi } from '@/api/users'
import { isApiError } from '@/api/http'
import type {
  BuildingVO,
  CommunityVO,
  OccupancyStatus,
  RoomPayload,
  RoomQuery,
  RoomVO,
} from '@/types/community'
import type { UserOptionVO } from '@/types/user'
import { OCCUPANCY_STATUS_OPTIONS } from '@/utils/labels'
import { formatNumber } from '@/utils/format'

/* -------------------------------------------------------------------------- */
/* 类型与状态                                                                  */
/* -------------------------------------------------------------------------- */

interface RoomFilter {
  communityId?: number
  buildingId?: number
  keyword: string
  occupancyStatus?: OccupancyStatus
}

interface RoomForm {
  communityId?: number
  buildingId?: number
  roomNo: string
  area: number | null
  ownerUserId: number | null
  occupancyStatus: OccupancyStatus
}

function emptyFilter(): RoomFilter {
  return { communityId: undefined, buildingId: undefined, keyword: '', occupancyStatus: undefined }
}

function emptyForm(): RoomForm {
  return {
    communityId: undefined,
    buildingId: undefined,
    roomNo: '',
    area: null,
    ownerUserId: null,
    occupancyStatus: 'OCCUPIED',
  }
}

const filters = reactive<RoomFilter>(emptyFilter())
const page = ref(1)
const size = ref(10)
const rows = ref<RoomVO[]>([])
const total = ref(0)
const loading = ref(false)
const errorText = ref('')

const communities = ref<CommunityVO[]>([])
const communitiesLoading = ref(false)
const communityError = ref('')

const filterBuildings = ref<BuildingVO[]>([])
const filterBuildingsLoading = ref(false)
const filterBuildingsError = ref('')

let requestSeq = 0
let filterBuildingSeq = 0

function errorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

function optionalNumber(value: unknown): number | undefined {
  if (value === null || value === undefined || value === '') return undefined
  const numeric = Number(value)
  return Number.isFinite(numeric) ? numeric : undefined
}

/* -------------------------------------------------------------------------- */
/* 列表加载（服务端分页 / 筛选）                                                */
/* -------------------------------------------------------------------------- */

function buildQuery(): RoomQuery {
  const query: RoomQuery = { page: page.value, size: size.value }
  const communityId = optionalNumber(filters.communityId)
  if (communityId !== undefined) query.communityId = communityId
  const buildingId = optionalNumber(filters.buildingId)
  if (buildingId !== undefined) query.buildingId = buildingId
  if (filters.occupancyStatus) query.occupancyStatus = filters.occupancyStatus
  const keyword = filters.keyword.trim()
  if (keyword) query.keyword = keyword
  return query
}

async function fetchRooms(): Promise<void> {
  const seq = ++requestSeq
  loading.value = true
  errorText.value = ''
  try {
    const result = await communityApi.listRooms(buildQuery(), { silent: true })
    if (seq !== requestSeq) return
    rows.value = result.list
    total.value = result.total
    const lastPage = Math.max(1, Math.ceil(result.total / size.value))
    if (page.value > lastPage) {
      page.value = lastPage
      if (result.total > 0) {
        void fetchRooms()
      }
    }
  } catch (error) {
    if (seq !== requestSeq) return
    errorText.value = errorMessage(error, '房屋列表加载失败，请稍后重试')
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

/** 楼栋筛选选项：跟随小区联动（未选小区时展示全部楼栋）。 */
async function loadFilterBuildings(): Promise<void> {
  const seq = ++filterBuildingSeq
  filterBuildingsLoading.value = true
  filterBuildingsError.value = ''
  try {
    const communityId = optionalNumber(filters.communityId)
    const params = communityId !== undefined ? { communityId } : {}
    const data = await communityApi.listBuildings(params, { silent: true })
    if (seq !== filterBuildingSeq) return
    filterBuildings.value = data
    const selected = optionalNumber(filters.buildingId)
    if (selected !== undefined && !data.some((item) => item.id === selected)) {
      filters.buildingId = undefined
    }
  } catch (error) {
    if (seq !== filterBuildingSeq) return
    filterBuildings.value = []
    filterBuildingsError.value = errorMessage(error, '楼栋选项加载失败，请稍后重试')
  } finally {
    if (seq === filterBuildingSeq) filterBuildingsLoading.value = false
  }
}

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / size.value)))

const hasActiveFilters = computed(
  () =>
    optionalNumber(filters.communityId) !== undefined ||
    optionalNumber(filters.buildingId) !== undefined ||
    Boolean(filters.occupancyStatus) ||
    filters.keyword.trim() !== '',
)

const emptyDescription = computed(() => {
  if (errorText.value) return '房屋列表暂时无法加载'
  return hasActiveFilters.value ? '没有符合条件的房屋' : '暂无房屋'
})

const emptyHint = computed(() => {
  if (errorText.value) return '请检查网络或后端服务后点击「重试」。'
  if (hasActiveFilters.value) return '可调整筛选条件，或点击「重置」查看全部房屋。'
  return '点击右上角「新增房屋」，为楼栋录入第一套房屋。'
})

function filterBuildingLabel(building: BuildingVO): string {
  return optionalNumber(filters.communityId) !== undefined
    ? building.name
    : `${building.communityName} · ${building.name}`
}

function applyFilters(): void {
  page.value = 1
  void fetchRooms()
}

function handleFilterCommunityChange(): void {
  filters.buildingId = undefined
  page.value = 1
  void loadFilterBuildings()
  void fetchRooms()
}

function handleFilterBuildingChange(): void {
  page.value = 1
  void fetchRooms()
}

function handleFilterOccupancyChange(): void {
  page.value = 1
  void fetchRooms()
}

function resetFilters(): void {
  Object.assign(filters, emptyFilter())
  page.value = 1
  void loadFilterBuildings()
  void fetchRooms()
}

function handlePageChange(nextPage: number): void {
  if (nextPage === page.value) return
  page.value = nextPage
  void fetchRooms()
}

function handleSizeChange(nextSize: number): void {
  if (nextSize === size.value) return
  size.value = nextSize
  page.value = 1
  void fetchRooms()
}

function reload(): void {
  void Promise.all([loadCommunities(), loadFilterBuildings(), fetchRooms()])
}

/* -------------------------------------------------------------------------- */
/* 新建 / 编辑表单                                                             */
/* -------------------------------------------------------------------------- */

const dialogVisible = ref(false)
const editing = ref<RoomVO | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive<RoomForm>(emptyForm())

const formBuildings = ref<BuildingVO[]>([])
const formBuildingsLoading = ref(false)
const formBuildingsError = ref('')
const ownerOptions = ref<UserOptionVO[]>([])
const ownerOptionsLoading = ref(false)
const ownerOptionsError = ref('')
const ownerOptionsLoaded = ref(false)

let formBuildingSeq = 0
let ownerSeq = 0

const isEdit = computed(() => editing.value !== null)
const dialogTitle = computed(() => (isEdit.value ? '编辑房屋' : '新增房屋'))

const buildingSelectOptions = computed<BuildingVO[]>(() => {
  const list = formBuildings.value
  const row = editing.value
  if (
    row &&
    form.communityId === row.communityId &&
    form.buildingId === row.buildingId &&
    !list.some((item) => item.id === row.buildingId)
  ) {
    return [
      {
        id: row.buildingId,
        communityId: row.communityId,
        communityName: row.communityName,
        code: '',
        name: row.buildingName,
        floors: 0,
        totalUnits: 0,
        roomCount: 0,
      },
      ...list,
    ]
  }
  return list
})

const ownerSelectOptions = computed<UserOptionVO[]>(() => {
  const list = ownerOptions.value
  const ownerId = form.ownerUserId
  const row = editing.value
  if (ownerId === null || list.some((item) => item.id === ownerId)) return list
  return [
    {
      id: ownerId,
      username: '',
      realName: row?.ownerName || `业主 #${ownerId}`,
      phone: row?.ownerPhone ?? '',
      communityId: row?.communityId,
      communityName: row?.communityName,
    },
    ...list,
  ]
})

const ownerMissing = computed(() => {
  if (!ownerOptionsLoaded.value || ownerOptionsError.value) return false
  const ownerId = form.ownerUserId
  if (ownerId === null) return false
  return !ownerOptions.value.some((item) => item.id === ownerId)
})

function clearValidation(): void {
  void nextTick(() => formRef.value?.clearValidate())
}

function defaultCommunityId(): number | undefined {
  const fromFilter = optionalNumber(filters.communityId)
  if (fromFilter !== undefined) return fromFilter
  if (communities.value.length === 1) return communities.value[0].id
  return undefined
}

async function loadFormBuildings(communityId: number | undefined): Promise<void> {
  const seq = ++formBuildingSeq
  formBuildingsError.value = ''
  if (communityId === undefined) {
    formBuildings.value = []
    formBuildingsLoading.value = false
    return
  }
  formBuildingsLoading.value = true
  try {
    const data = await communityApi.listBuildings({ communityId }, { silent: true })
    if (seq !== formBuildingSeq) return
    formBuildings.value = data
    if (form.buildingId !== undefined && !data.some((item) => item.id === form.buildingId)) {
      form.buildingId = undefined
    }
  } catch (error) {
    if (seq !== formBuildingSeq) return
    formBuildings.value = []
    formBuildingsError.value = errorMessage(error, '楼栋选项加载失败，请稍后重试')
  } finally {
    if (seq === formBuildingSeq) formBuildingsLoading.value = false
  }
}

async function loadOwnerOptions(communityId: number | undefined): Promise<void> {
  const seq = ++ownerSeq
  ownerOptionsError.value = ''
  ownerOptionsLoaded.value = false
  if (communityId === undefined) {
    ownerOptions.value = []
    ownerOptionsLoading.value = false
    ownerOptionsLoaded.value = true
    return
  }
  ownerOptionsLoading.value = true
  try {
    const data = await userApi.options({ role: 'OWNER', communityId }, { silent: true })
    if (seq !== ownerSeq) return
    ownerOptions.value = data
  } catch (error) {
    if (seq !== ownerSeq) return
    ownerOptions.value = []
    ownerOptionsError.value = errorMessage(error, '业主选项加载失败，请稍后重试')
  } finally {
    if (seq === ownerSeq) {
      ownerOptionsLoading.value = false
      ownerOptionsLoaded.value = true
    }
  }
}

function ownerOptionLabel(option: UserOptionVO): string {
  const name = option.realName || option.username || `用户 #${option.id}`
  return option.phone ? `${name} · ${option.phone}` : name
}

function resetDialogData(): void {
  formBuildings.value = []
  ownerOptions.value = []
  formBuildingsError.value = ''
  ownerOptionsError.value = ''
  formBuildingsLoading.value = false
  ownerOptionsLoading.value = false
  ownerOptionsLoaded.value = false
  formBuildingSeq += 1
  ownerSeq += 1
}

function openCreate(): void {
  editing.value = null
  Object.assign(form, emptyForm(), { communityId: defaultCommunityId() })
  resetDialogData()
  dialogVisible.value = true
  clearValidation()
  if (form.communityId !== undefined) {
    void loadFormBuildings(form.communityId)
    void loadOwnerOptions(form.communityId)
  }
}

async function openEdit(row: RoomVO): Promise<void> {
  editing.value = row
  Object.assign(form, {
    communityId: row.communityId,
    buildingId: row.buildingId,
    roomNo: row.roomNo,
    area: Number(row.area),
    ownerUserId: row.ownerUserId ?? null,
    occupancyStatus: row.occupancyStatus,
  })
  resetDialogData()
  dialogVisible.value = true
  clearValidation()
  await Promise.all([loadFormBuildings(row.communityId), loadOwnerOptions(row.communityId)])
}

function handleDialogClosed(): void {
  editing.value = null
  Object.assign(form, emptyForm())
  resetDialogData()
}

function handleFormCommunityChange(): void {
  form.buildingId = undefined
  form.ownerUserId = null
  const communityId = optionalNumber(form.communityId)
  void loadFormBuildings(communityId)
  void loadOwnerOptions(communityId)
  void nextTick(() => formRef.value?.clearValidate(['buildingId', 'ownerUserId']))
}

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

function areaRule(_rule: unknown, value: unknown, callback: RuleCallback): void {
  if (value === null || value === undefined || value === '') {
    callback(new Error('请输入房屋面积'))
    return
  }
  const numeric = typeof value === 'number' ? value : Number(value)
  if (!Number.isFinite(numeric) || numeric <= 0) {
    callback(new Error('房屋面积必须大于 0'))
    return
  }
  if (numeric > 999999.99) {
    callback(new Error('房屋面积不能超过 999999.99 ㎡'))
    return
  }
  if (Math.abs(Math.round(numeric * 100) / 100 - numeric) > 1e-9) {
    callback(new Error('房屋面积最多保留 2 位小数'))
    return
  }
  callback()
}

const formRules: FormRules<RoomForm> = {
  communityId: [{ required: true, message: '请选择所属小区', trigger: 'change' }],
  buildingId: [{ required: true, message: '请选择所属楼栋', trigger: 'change' }],
  roomNo: [{ validator: requiredText('请输入房号', 30), trigger: 'blur' }],
  area: [{ validator: areaRule, trigger: ['blur', 'change'] }],
  occupancyStatus: [{ required: true, message: '请选择入住状态', trigger: 'change' }],
}

async function submitForm(): Promise<void> {
  if (saving.value || !formRef.value) return
  try {
    const valid = await formRef.value.validate()
    if (!valid) return
  } catch {
    return
  }
  const buildingId = optionalNumber(form.buildingId)
  const area = form.area
  if (buildingId === undefined) {
    ElMessage.warning('请选择所属楼栋')
    return
  }
  if (typeof area !== 'number' || !Number.isFinite(area)) {
    ElMessage.warning('请输入有效的房屋面积')
    return
  }
  const payload: RoomPayload = {
    buildingId,
    roomNo: form.roomNo.trim(),
    area,
    ownerUserId: form.ownerUserId ?? null,
    occupancyStatus: form.occupancyStatus,
  }
  saving.value = true
  try {
    if (editing.value) {
      await communityApi.updateRoom(editing.value.id, payload, { silent: true })
      ElMessage.success('房屋信息已更新')
    } else {
      await communityApi.createRoom(payload, { silent: true })
      ElMessage.success('房屋已新增')
    }
    dialogVisible.value = false
    if (!editing.value) page.value = 1
    await fetchRooms()
  } catch (error) {
    ElMessage.error(errorMessage(error, '保存房屋失败，请稍后重试'))
  } finally {
    saving.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 删除                                                                        */
/* -------------------------------------------------------------------------- */

const deletingId = ref<number | null>(null)

async function handleDelete(row: RoomVO): Promise<void> {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确定删除「${row.communityName} · ${row.buildingName} · ${row.roomNo}」吗？存在关联报修、诉求或账单的房屋无法删除，删除后不可恢复。`,
      '删除房屋',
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
    await communityApi.removeRoom(row.id, { silent: true })
    ElMessage.success('房屋已删除')
    await fetchRooms()
  } catch (error) {
    // 409（如：该房屋存在关联的报修、诉求或账单，无法删除）等后端中文提示原样展示
    ElMessage.error(errorMessage(error, '删除房屋失败，请稍后重试'))
  } finally {
    deletingId.value = null
  }
}

onMounted(() => {
  void Promise.all([loadCommunities(), loadFilterBuildings(), fetchRooms()])
})
</script>

<template>
  <div class="room-page">
    <PageHeader
      eyebrow="基础信息"
      title="房屋管理"
      description="管理房屋档案、业主绑定与入住状态，支撑报修、诉求与费用账单的房屋归属；物业工作人员与管理员均可维护。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="reload">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新增房屋</el-button>
      </template>
    </PageHeader>

    <p class="page-note">
      <el-icon><InfoFilled /></el-icon>
      <span>
        房屋的小区归属由楼栋自动推导；同一楼栋内房号不可重复，面积需大于 0 并保留 2 位小数。业主为选填（仅列出该小区启用状态的业主），不选择即「未绑定业主」。
      </span>
    </p>

    <!-- 筛选区 -->
    <section class="filter-bar" aria-label="房屋筛选">
      <div class="filter-bar__main">
        <div class="filter-field">
          <label class="filter-field__label" for="room-community">小区</label>
          <el-select
            id="room-community"
            v-model="filters.communityId"
            class="filter-control filter-control--community"
            placeholder="全部小区"
            clearable
            filterable
            :loading="communitiesLoading"
            @change="handleFilterCommunityChange"
          >
            <el-option v-for="item in communities" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="room-building">楼栋</label>
          <el-select
            id="room-building"
            v-model="filters.buildingId"
            class="filter-control filter-control--building"
            placeholder="全部楼栋"
            clearable
            filterable
            :loading="filterBuildingsLoading"
            :disabled="filterBuildingsLoading && filterBuildings.length === 0 && Boolean(filters.communityId)"
            @change="handleFilterBuildingChange"
          >
            <el-option
              v-for="item in filterBuildings"
              :key="item.id"
              :label="filterBuildingLabel(item)"
              :value="item.id"
            />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="room-occupancy">入住状态</label>
          <el-select
            id="room-occupancy"
            v-model="filters.occupancyStatus"
            class="filter-control filter-control--occupancy"
            placeholder="全部状态"
            clearable
            @change="handleFilterOccupancyChange"
          >
            <el-option
              v-for="item in OCCUPANCY_STATUS_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="room-keyword">关键字</label>
          <el-input
            id="room-keyword"
            v-model="filters.keyword"
            class="filter-control filter-control--keyword"
            placeholder="房号 / 业主 / 手机号"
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

    <div v-if="communityError || filterBuildingsError" class="inline-alert" role="alert">
      <el-icon><InfoFilled /></el-icon>
      <span v-if="communityError">小区筛选选项加载失败：{{ communityError }}</span>
      <span v-else>楼栋筛选选项加载失败：{{ filterBuildingsError }}</span>
      <el-button
        link
        type="primary"
        :loading="communitiesLoading || filterBuildingsLoading"
        @click="communityError ? loadCommunities() : loadFilterBuildings()"
      >
        重试
      </el-button>
    </div>

    <!-- 列表 -->
    <section class="panel" aria-label="房屋列表">
      <header class="panel__head">
        <div>
          <h2 class="panel__title">
            <el-icon><HomeFilled /></el-icon>
            房屋列表
          </h2>
          <p class="panel__sub">共 {{ formatNumber(total) }} 户房屋，第 {{ page }} / {{ totalPages }} 页</p>
        </div>
        <div class="panel__head-right">
          <el-tag v-if="hasActiveFilters" type="info" effect="plain" round size="small">已应用筛选</el-tag>
        </div>
      </header>

      <div v-if="errorText" class="load-alert" role="alert">
        <el-icon><InfoFilled /></el-icon>
        <span>房屋列表加载失败：{{ errorText }}</span>
        <el-button link type="primary" :loading="loading" @click="fetchRooms">重试</el-button>
      </div>

      <div class="table-wrap">
        <el-table
          v-loading="loading"
          :data="rows"
          row-key="id"
          class="data-table"
          element-loading-text="正在加载房屋…"
        >
          <el-table-column label="小区" min-width="112" show-overflow-tooltip>
            <template #default="{ row }">{{ row.communityName || '—' }}</template>
          </el-table-column>
          <el-table-column label="楼栋" min-width="84" show-overflow-tooltip>
            <template #default="{ row }">{{ row.buildingName || '—' }}</template>
          </el-table-column>
          <el-table-column label="房号" width="100">
            <template #default="{ row }">
              <span class="cell-strong">{{ row.roomNo }}</span>
            </template>
          </el-table-column>
          <el-table-column label="面积" width="104" align="right">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatNumber(row.area, 2) }} ㎡</span>
            </template>
          </el-table-column>
          <el-table-column label="业主姓名 / 电话" min-width="168">
            <template #default="{ row }">
              <template v-if="row.ownerUserId">
                <div class="owner-cell">
                  <span class="owner-cell__name">{{ row.ownerName || `用户 #${row.ownerUserId}` }}</span>
                  <span v-if="row.ownerPhone" class="owner-cell__phone tabular-nums">{{ row.ownerPhone }}</span>
                </div>
              </template>
              <el-tag v-else type="info" effect="plain" size="small" round>未绑定业主</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="入住状态" width="100" align="center">
            <template #default="{ row }">
              <StatusTag type="occupancyStatus" :value="row.occupancyStatus" :fallback="row.occupancyLabel" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="136" fixed="right">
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
              <el-button v-if="errorText" :icon="Refresh" :loading="loading" @click="fetchRooms">重试</el-button>
              <el-button v-else-if="hasActiveFilters" :icon="RefreshLeft" @click="resetFilters">重置筛选</el-button>
              <el-button v-else type="primary" :icon="Plus" @click="openCreate">新增房屋</el-button>
            </PageEmpty>
          </template>
        </el-table>
      </div>

      <div v-if="total > 0" class="pagination-row">
        <span class="pagination-summary">第 {{ page }} / {{ totalPages }} 页 · 共 {{ formatNumber(total) }} 户房屋</span>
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

    <!-- 新增 / 编辑房屋 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="700px"
      :close-on-click-modal="false"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      destroy-on-close
      @closed="handleDialogClosed"
    >
      <p class="dialog-tip">
        <el-icon><InfoFilled /></el-icon>
        <span>
          所属小区仅用于筛选楼栋 / 业主选项，不会提交；房屋归属以所选楼栋所在小区为准。业主可不选；清空选择即解除绑定。
        </span>
      </p>

      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" @submit.prevent>
        <div class="form-grid">
          <el-form-item label="所属小区" prop="communityId">
            <el-select
              v-model="form.communityId"
              placeholder="请选择所属小区（先选小区再选楼栋）"
              filterable
              :loading="communitiesLoading"
              class="form-control"
              @change="handleFormCommunityChange"
            >
              <el-option v-for="item in communities" :key="item.id" :label="item.name" :value="item.id" />
            </el-select>
            <p v-if="communityError" class="field-hint field-hint--error">
              小区选项加载失败：{{ communityError }}
              <el-button link type="primary" size="small" @click="loadCommunities">重试</el-button>
            </p>
          </el-form-item>
          <el-form-item label="所属楼栋" prop="buildingId">
            <el-select
              v-model="form.buildingId"
              placeholder="请选择所属楼栋"
              filterable
              :loading="formBuildingsLoading"
              :disabled="form.communityId === undefined"
              class="form-control"
            >
              <el-option
                v-for="item in buildingSelectOptions"
                :key="item.id"
                :label="item.name"
                :value="item.id"
              />
            </el-select>
            <p v-if="formBuildingsError" class="field-hint field-hint--error">
              楼栋选项加载失败：{{ formBuildingsError }}
              <el-button link type="primary" size="small" @click="loadFormBuildings(optionalNumber(form.communityId))">
                重试
              </el-button>
            </p>
            <p v-else-if="form.communityId === undefined" class="field-hint">请先选择所属小区。</p>
          </el-form-item>
          <el-form-item label="房号" prop="roomNo">
            <el-input
              v-model="form.roomNo"
              placeholder="如 1-101"
              maxlength="30"
              show-word-limit
              clearable
            />
          </el-form-item>
          <el-form-item label="建筑面积（㎡）" prop="area">
            <el-input-number
              v-model="form.area"
              class="form-control"
              :min="0.01"
              :max="999999.99"
              :precision="2"
              :step="1"
              controls-position="right"
              placeholder="请输入面积"
            />
            <p class="field-hint">必须大于 0，最多保留 2 位小数。</p>
          </el-form-item>
          <el-form-item label="绑定业主" prop="ownerUserId" class="form-grid__full">
            <el-select
              v-model="form.ownerUserId"
              class="form-control"
              placeholder="未绑定业主（可清空）"
              clearable
              filterable
              :value-on-clear="null"
              :loading="ownerOptionsLoading"
              :disabled="form.communityId === undefined"
            >
              <el-option
                v-for="item in ownerSelectOptions"
                :key="item.id"
                :label="ownerOptionLabel(item)"
                :value="item.id"
              />
            </el-select>
            <p v-if="ownerOptionsError" class="field-hint field-hint--error">
              业主选项加载失败：{{ ownerOptionsError }}
              <el-button link type="primary" size="small" @click="loadOwnerOptions(optionalNumber(form.communityId))">
                重试
              </el-button>
            </p>
            <p v-else-if="ownerMissing" class="field-hint field-hint--error">
              当前绑定业主不在该小区启用业主列表中（可能已停用），请重新选择或清空绑定后再保存。
            </p>
            <p v-else class="field-hint">
              仅可选该小区启用状态的业主账号；不选择即「未绑定业主」，清空选择可解除绑定。
              <template v-if="form.communityId !== undefined && !ownerOptionsLoading && !ownerOptionsError">
                当前小区可选 {{ ownerOptions.length }} 位业主。
              </template>
            </p>
          </el-form-item>
          <el-form-item label="入住状态" prop="occupancyStatus" class="form-grid__full">
            <el-radio-group v-model="form.occupancyStatus">
              <el-radio v-for="item in OCCUPANCY_STATUS_OPTIONS" :key="item.value" :value="item.value">
                {{ item.label }}
              </el-radio>
            </el-radio-group>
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
.room-page {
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
  gap: 10px 16px;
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
  width: 162px;
}

.filter-control--building {
  width: 160px;
}

.filter-control--occupancy {
  width: 110px;
}

.filter-control--keyword {
  width: 206px;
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

.panel__head-right {
  display: flex;
  align-items: center;
  gap: 8px;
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

.owner-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.owner-cell__name {
  color: var(--c-text);
  font-size: 13px;
  font-weight: 500;
  line-height: 1.45;
}

.owner-cell__phone {
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.4;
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
