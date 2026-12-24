<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { Delete, Edit, Plus, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import PageEmpty from '@/components/PageEmpty.vue'
import StatusTag from '@/components/StatusTag.vue'
import { billingApi } from '@/api/billing'
import { isApiError } from '@/api/http'
import type {
  BuildingOption,
  OwnerOption,
  ParkingSpacePayload,
  ParkingSpaceVO,
} from '@/types/billing'
import type { CommunityOption } from '@/types/community'
import { PARKING_STATUS_OPTIONS } from '@/utils/labels'
import { formatClock } from '@/utils/format'

defineProps<{ communityOptions: CommunityOption[] }>()

/* -------------------------------------------------------------------------- */
/* 列表与筛选                                                                  */
/* -------------------------------------------------------------------------- */

const filters = reactive({
  communityId: null as number | null,
  keyword: '',
})

const rows = ref<ParkingSpaceVO[]>([])
const loading = ref(false)
const errorMessage = ref('')
const lastUpdatedAt = ref<Date | null>(null)
let listSeq = 0

const activeCount = computed(() => rows.value.filter((row) => row.status === 'ACTIVE').length)
const inactiveCount = computed(() => rows.value.filter((row) => row.status !== 'ACTIVE').length)

function buildQuery(): { communityId?: number; keyword?: string } {
  const query: { communityId?: number; keyword?: string } = {}
  if (filters.communityId) query.communityId = filters.communityId
  if (filters.keyword.trim()) query.keyword = filters.keyword.trim()
  return query
}

async function loadList(): Promise<void> {
  const seq = ++listSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const list = await billingApi.parkingSpaces.list(buildQuery(), { silent: true })
    if (seq !== listSeq) return
    rows.value = Array.isArray(list) ? list : []
    lastUpdatedAt.value = new Date()
  } catch (error) {
    if (seq !== listSeq) return
    errorMessage.value = isApiError(error) ? error.message : '停车位列表加载失败，请稍后重试'
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function handleSearch(): void {
  void loadList()
}

function handleReset(): void {
  filters.communityId = null
  filters.keyword = ''
  void loadList()
}

function handleCommunityChange(): void {
  void loadList()
}

/* -------------------------------------------------------------------------- */
/* 表单下拉（楼栋 / 业主，随小区联动）                                         */
/* -------------------------------------------------------------------------- */

const buildingOptions = ref<BuildingOption[]>([])
const ownerOptions = ref<OwnerOption[]>([])
const optionsLoading = ref(false)
const optionsError = ref('')
let optionSeq = 0

async function loadFormOptions(communityId: number | null): Promise<void> {
  buildingOptions.value = []
  ownerOptions.value = []
  optionsError.value = ''
  if (!communityId) return
  const seq = ++optionSeq
  optionsLoading.value = true
  try {
    const [buildings, owners] = await Promise.all([
      billingApi.options.buildings(communityId, { silent: true }),
      billingApi.options.owners(communityId, { silent: true }),
    ])
    if (seq !== optionSeq) return
    buildingOptions.value = buildings ?? []
    ownerOptions.value = owners ?? []
  } catch (error) {
    if (seq !== optionSeq) return
    optionsError.value = isApiError(error) ? error.message : '楼栋 / 业主选项加载失败，可稍后重试'
  } finally {
    if (seq === optionSeq) optionsLoading.value = false
  }
}

function handleFormCommunityChange(): void {
  form.buildingId = null
  form.ownerUserId = null
  void loadFormOptions(form.communityId)
}

/* -------------------------------------------------------------------------- */
/* 新增 / 编辑                                                                 */
/* -------------------------------------------------------------------------- */

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const submitLoading = ref(false)
const formError = ref('')
const form = reactive({
  communityId: null as number | null,
  buildingId: null as number | null,
  spaceNo: '',
  ownerUserId: null as number | null,
  plateNumber: '',
  status: 'ACTIVE',
})

const isEdit = computed(() => editingId.value !== null)
const dialogTitle = computed(() => (isEdit.value ? '编辑停车位' : '新建停车位'))

const rules: FormRules = {
  communityId: [{ required: true, message: '请选择小区', trigger: 'change' }],
  spaceNo: [
    { required: true, whitespace: true, message: '请输入车位编号', trigger: 'blur' },
    { max: 30, message: '车位编号不能超过 30 个字符', trigger: 'blur' },
  ],
  plateNumber: [{ max: 20, message: '车牌号不能超过 20 个字符', trigger: 'blur' }],
}

function resetForm(): void {
  editingId.value = null
  form.communityId = null
  form.buildingId = null
  form.spaceNo = ''
  form.ownerUserId = null
  form.plateNumber = ''
  form.status = 'ACTIVE'
  formError.value = ''
  optionsError.value = ''
  buildingOptions.value = []
  ownerOptions.value = []
  formRef.value?.clearValidate()
}

function openCreate(): void {
  resetForm()
  form.communityId = filters.communityId
  dialogVisible.value = true
  if (form.communityId) void loadFormOptions(form.communityId)
}

function openEdit(row: ParkingSpaceVO): void {
  resetForm()
  editingId.value = row.id
  form.communityId = row.communityId
  form.buildingId = row.buildingId
  form.spaceNo = row.spaceNo
  form.ownerUserId = row.ownerUserId
  form.plateNumber = row.plateNumber || ''
  form.status = row.status || 'ACTIVE'
  dialogVisible.value = true
  void loadFormOptions(row.communityId)
}

function handleDialogClosed(): void {
  resetForm()
}

function actionErrorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

async function submit(): Promise<void> {
  if (submitLoading.value) return
  if (formRef.value) {
    try {
      await formRef.value.validate()
    } catch {
      return
    }
  }
  if (!form.communityId) {
    formError.value = '请选择小区'
    return
  }
  const payload: ParkingSpacePayload = {
    communityId: form.communityId,
    buildingId: form.buildingId,
    spaceNo: form.spaceNo.trim(),
    ownerUserId: form.ownerUserId,
    plateNumber: form.plateNumber.trim(),
    status: form.status,
  }
  submitLoading.value = true
  formError.value = ''
  try {
    if (editingId.value !== null) {
      await billingApi.parkingSpaces.update(editingId.value, payload, { silent: true })
      ElMessage.success('停车位已更新')
    } else {
      await billingApi.parkingSpaces.create(payload, { silent: true })
      ElMessage.success('停车位已新建')
    }
    dialogVisible.value = false
    await loadList()
  } catch (error) {
    formError.value = actionErrorMessage(error, '保存停车位失败，请稍后重试')
  } finally {
    submitLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 删除                                                                        */
/* -------------------------------------------------------------------------- */

const deletingId = ref<number | null>(null)

async function handleDelete(row: ParkingSpaceVO): Promise<void> {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确认删除停车位「${row.spaceNo}」（${row.communityName}${row.buildingName ? ` · ${row.buildingName}` : ''}）？若该车位已生成账单将无法删除，并会提示冲突原因。`,
      '删除停车位',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    await billingApi.parkingSpaces.remove(row.id, { silent: true })
    ElMessage.success('停车位已删除')
    await loadList()
  } catch (error) {
    ElMessage.error(actionErrorMessage(error, '删除停车位失败，请稍后重试'))
    await loadList()
  } finally {
    deletingId.value = null
  }
}

onMounted(() => {
  void loadList()
})
</script>

<template>
  <div class="billing-tab">
    <div class="billing-toolbar">
      <div>
        <h3 class="billing-toolbar__title">停车位</h3>
        <p class="billing-toolbar__sub">
          维护小区车位、业主与车牌信息；仅「使用中」且已绑定业主的车位参与停车费账单生成。
        </p>
      </div>
      <div class="billing-toolbar__actions">
        <el-button :icon="Refresh" :loading="loading" @click="loadList">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建停车位</el-button>
      </div>
    </div>

    <section class="billing-filter-card" aria-label="停车位筛选">
      <div class="billing-filter-grid">
        <div class="billing-field">
          <label class="billing-field__label" for="parking-community">小区</label>
          <el-select
            id="parking-community"
            v-model="filters.communityId"
            placeholder="全部小区"
            clearable
            filterable
            @change="handleCommunityChange"
          >
            <el-option
              v-for="item in communityOptions"
              :key="item.id"
              :label="item.name"
              :value="item.id"
            />
          </el-select>
        </div>
        <div class="billing-field billing-field--wide">
          <label class="billing-field__label" for="parking-keyword">关键字</label>
          <el-input
            id="parking-keyword"
            v-model="filters.keyword"
            placeholder="车位号 / 车牌 / 业主姓名"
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

    <div class="billing-stats" aria-label="停车位概览">
      <span class="billing-stat"><span>车位数量</span><b>{{ rows.length }}</b><span>个</span></span>
      <span class="billing-stat billing-stat--ok"><span>使用中</span><b>{{ activeCount }}</b></span>
      <span class="billing-stat"><span>已停用</span><b>{{ inactiveCount }}</b></span>
    </div>

    <section class="billing-table-card" aria-label="停车位列表">
      <header class="billing-table-head">
        <div>
          <h2 class="billing-table-title">停车位列表</h2>
          <p class="billing-table-sub">共 {{ rows.length }} 个车位，按小区、楼栋与车位号展示。</p>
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
        :title="`停车位加载失败：${errorMessage}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadList">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="loading"
        element-loading-text="正在加载停车位…"
        :data="rows"
        row-key="id"
        stripe
        class="billing-table"
      >
        <el-table-column label="小区" min-width="136" show-overflow-tooltip>
          <template #default="{ row }">{{ row.communityName }}</template>
        </el-table-column>
        <el-table-column label="楼栋" min-width="96">
          <template #default="{ row }">{{ row.buildingName || '—' }}</template>
        </el-table-column>
        <el-table-column label="车位号" min-width="114">
          <template #default="{ row }">
            <span class="billing-cell-strong">{{ row.spaceNo }}</span>
          </template>
        </el-table-column>
        <el-table-column label="业主" min-width="100">
          <template #default="{ row }">
            <span :class="row.ownerName ? '' : 'billing-cell-muted'">{{ row.ownerName || '未绑定' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="车牌号" min-width="124">
          <template #default="{ row }">
            <span :class="row.plateNumber ? '' : 'billing-cell-muted'">{{ row.plateNumber || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="92">
          <template #default="{ row }">
            <StatusTag type="parkingStatus" :value="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="140" fixed="right">
          <template #default="{ row }">
            <div class="billing-row-actions">
              <el-button link type="primary" size="small" :icon="Edit" @click="openEdit(row)">
                编辑
              </el-button>
              <el-button
                link
                type="danger"
                size="small"
                :icon="Delete"
                :loading="deletingId === row.id"
                @click="handleDelete(row)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="errorMessage ? '停车位加载失败' : '暂无停车位'"
            :hint="errorMessage ? '请点击上方重新加载，或稍后重试。' : '可为小区新建停车位，并绑定业主、车牌与楼栋；筛选条件可重新调整。'"
          >
            <el-button v-if="!errorMessage" type="primary" :icon="Plus" @click="openCreate">
              新建停车位
            </el-button>
          </PageEmpty>
        </template>
      </el-table>
    </section>

    <!-- 新建 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="560px"
      :close-on-click-modal="false"
      @closed="handleDialogClosed"
    >
      <el-alert
        v-if="formError"
        :title="formError"
        type="error"
        :closable="false"
        show-icon
        class="billing-dialog-error"
      />
      <el-alert
        v-if="optionsError"
        :title="optionsError"
        type="warning"
        :closable="false"
        show-icon
        class="billing-dialog-error"
      />
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent="submit"
      >
        <div class="billing-form-grid">
          <el-form-item label="小区" prop="communityId">
            <el-select
              v-model="form.communityId"
              placeholder="请选择小区"
              filterable
              style="width: 100%"
              @change="handleFormCommunityChange"
            >
              <el-option
                v-for="item in communityOptions"
                :key="item.id"
                :label="item.name"
                :value="item.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="楼栋（选填）">
            <el-select
              v-model="form.buildingId"
              placeholder="请选择楼栋"
              clearable
              filterable
              :loading="optionsLoading"
              :disabled="!form.communityId"
              style="width: 100%"
            >
              <el-option
                v-for="item in buildingOptions"
                :key="item.id"
                :label="item.name"
                :value="item.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="车位编号" prop="spaceNo">
            <el-input v-model="form.spaceNo" placeholder="例如：B1-001" maxlength="30" show-word-limit />
          </el-form-item>
          <el-form-item label="状态">
            <el-select v-model="form.status" placeholder="请选择状态" style="width: 100%">
              <el-option
                v-for="item in PARKING_STATUS_OPTIONS"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="绑定业主（选填）">
            <el-select
              v-model="form.ownerUserId"
              placeholder="请选择业主"
              clearable
              filterable
              :loading="optionsLoading"
              :disabled="!form.communityId"
              style="width: 100%"
            >
              <el-option
                v-for="item in ownerOptions"
                :key="item.id"
                :label="`${item.realName || item.username}${item.phone ? ` · ${item.phone}` : ''}`"
                :value="item.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="车牌号（选填）" prop="plateNumber">
            <el-input v-model="form.plateNumber" placeholder="例如：沪A·D12345" maxlength="20" show-word-limit />
          </el-form-item>
        </div>
        <p class="billing-form-hint">
          同小区内车位编号唯一；仅「使用中」且已绑定业主的车位参与停车费账单生成。修改小区将清空已选楼栋与业主。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="submit">
          {{ isEdit ? '保存修改' : '确认新建' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>
