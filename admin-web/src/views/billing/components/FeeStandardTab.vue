<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { Edit, Plus, Refresh, RefreshLeft } from '@element-plus/icons-vue'
import PageEmpty from '@/components/PageEmpty.vue'
import StatusTag from '@/components/StatusTag.vue'
import { billingApi } from '@/api/billing'
import { isApiError } from '@/api/http'
import type { FeeStandardCreatePayload, FeeStandardVO } from '@/types/billing'
import type { CommunityOption } from '@/types/community'
import {
  FEE_STANDARD_STATUS_OPTIONS,
  FEE_TYPE_OPTIONS,
} from '@/utils/labels'
import { formatClock, formatMoney, toDateString } from '@/utils/format'

defineProps<{ communityOptions: CommunityOption[] }>()

const filterCommunityId = ref<number | null>(null)
const rows = ref<FeeStandardVO[]>([])
const loading = ref(false)
const errorMessage = ref('')
const lastUpdatedAt = ref<Date | null>(null)
let listSeq = 0

const activeCount = computed(() => rows.value.filter((row) => row.status === 'ACTIVE').length)
const inactiveCount = computed(() => rows.value.filter((row) => row.status !== 'ACTIVE').length)

async function loadList(): Promise<void> {
  const seq = ++listSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const list = await billingApi.feeStandards.list(filterCommunityId.value ?? undefined, { silent: true })
    if (seq !== listSeq) return
    rows.value = Array.isArray(list) ? list : []
    lastUpdatedAt.value = new Date()
  } catch (error) {
    if (seq !== listSeq) return
    errorMessage.value = isApiError(error) ? error.message : '收费标准加载失败，请稍后重试'
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function handleCommunityChange(): void {
  void loadList()
}

function handleReset(): void {
  filterCommunityId.value = null
  void loadList()
}

/* -------------------------------------------------------------------------- */
/* 新增 / 编辑收费标准                                                         */
/* -------------------------------------------------------------------------- */

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const submitLoading = ref(false)
const formError = ref('')
const form = reactive({
  communityId: null as number | null,
  feeType: '',
  name: '',
  unitPrice: undefined as number | undefined,
  unit: '',
  effectiveDate: '',
  status: 'ACTIVE',
})

const isEdit = computed(() => editingId.value !== null)
const dialogTitle = computed(() => (isEdit.value ? '编辑收费标准' : '新增收费标准'))

const rules: FormRules = {
  communityId: [{ required: true, message: '请选择小区', trigger: 'change' }],
  feeType: [{ required: true, message: '请选择收费类型', trigger: 'change' }],
  name: [
    { required: true, whitespace: true, message: '请输入收费标准名称', trigger: 'blur' },
    { max: 80, message: '名称不能超过 80 个字符', trigger: 'blur' },
  ],
  unitPrice: [{ required: true, message: '请输入单价', trigger: 'change' }],
  unit: [
    { required: true, whitespace: true, message: '请输入计费单位', trigger: 'blur' },
    { max: 30, message: '计费单位不能超过 30 个字符', trigger: 'blur' },
  ],
  effectiveDate: [{ required: true, message: '请选择生效日期', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
}

function resetForm(): void {
  editingId.value = null
  form.communityId = null
  form.feeType = ''
  form.name = ''
  form.unitPrice = undefined
  form.unit = ''
  form.effectiveDate = ''
  form.status = 'ACTIVE'
  formError.value = ''
  formRef.value?.clearValidate()
}

function openCreate(): void {
  resetForm()
  form.communityId = filterCommunityId.value
  form.effectiveDate = toDateString(new Date())
  dialogVisible.value = true
}

function openEdit(row: FeeStandardVO): void {
  resetForm()
  editingId.value = row.id
  form.communityId = row.communityId
  form.feeType = row.feeType
  form.name = row.name
  form.unitPrice = Number(row.unitPrice)
  form.unit = row.unit
  form.effectiveDate = row.effectiveDate
  form.status = row.status || 'ACTIVE'
  dialogVisible.value = true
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
  if (!form.communityId || !form.feeType) {
    formError.value = '请选择小区与收费类型'
    return
  }
  const price = Number(form.unitPrice)
  if (!Number.isFinite(price) || price <= 0) {
    formError.value = '单价必须大于 0'
    return
  }
  if (Number(price.toFixed(2)) !== price) {
    formError.value = '单价最多保留 2 位小数'
    return
  }

  const base = {
    name: form.name.trim(),
    unitPrice: price,
    unit: form.unit.trim(),
    effectiveDate: form.effectiveDate,
    status: form.status,
  }

  submitLoading.value = true
  formError.value = ''
  try {
    if (editingId.value !== null) {
      await billingApi.feeStandards.update(editingId.value, base, { silent: true })
      ElMessage.success('收费标准已更新')
    } else {
      const payload: FeeStandardCreatePayload = {
        communityId: form.communityId,
        feeType: form.feeType,
        ...base,
      }
      await billingApi.feeStandards.create(payload, { silent: true })
      ElMessage.success('收费标准已新增')
    }
    dialogVisible.value = false
    await loadList()
  } catch (error) {
    formError.value = actionErrorMessage(error, '保存收费标准失败，请稍后重试')
  } finally {
    submitLoading.value = false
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
        <h3 class="billing-toolbar__title">收费标准</h3>
        <p class="billing-toolbar__sub">
          每个小区 + 收费类型唯一一条标准；仅生效中的标准参与月度账单生成。同小区同类型冲突时将提示。
        </p>
      </div>
      <div class="billing-toolbar__actions">
        <el-button :icon="Refresh" :loading="loading" @click="loadList">刷新</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新增收费标准</el-button>
      </div>
    </div>

    <section class="billing-filter-card" aria-label="收费标准筛选">
      <div class="billing-filter-grid">
        <div class="billing-field">
          <label class="billing-field__label" for="standard-community">小区</label>
          <el-select
            id="standard-community"
            v-model="filterCommunityId"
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
        <div class="billing-actions">
          <el-button v-if="filterCommunityId" :icon="RefreshLeft" @click="handleReset">重置</el-button>
        </div>
      </div>
    </section>

    <div class="billing-stats" aria-label="收费标准概览">
      <span class="billing-stat"><span>当前标准</span><b>{{ rows.length }}</b><span>条</span></span>
      <span class="billing-stat billing-stat--ok"><span>生效中</span><b>{{ activeCount }}</b></span>
      <span class="billing-stat"><span>已停用</span><b>{{ inactiveCount }}</b></span>
    </div>

    <section class="billing-table-card" aria-label="收费标准列表">
      <header class="billing-table-head">
        <div>
          <h2 class="billing-table-title">收费标准列表</h2>
          <p class="billing-table-sub">按小区与收费类型展示；单价与生效日期以当前标准为准。</p>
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
        :title="`收费标准加载失败：${errorMessage}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadList">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="loading"
        element-loading-text="正在加载收费标准…"
        :data="rows"
        row-key="id"
        stripe
        class="billing-table"
      >
        <el-table-column label="小区" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.communityName }}</template>
        </el-table-column>
        <el-table-column label="类型" min-width="96">
          <template #default="{ row }">
            <StatusTag type="feeType" :value="row.feeType" :fallback="row.feeTypeLabel" />
          </template>
        </el-table-column>
        <el-table-column label="名称" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="billing-cell-strong">{{ row.name }}</span>
          </template>
        </el-table-column>
        <el-table-column label="单价" min-width="110" align="right">
          <template #default="{ row }">
            <span class="billing-amount">{{ formatMoney(row.unitPrice) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="单位" min-width="112">
          <template #default="{ row }">{{ row.unit }}</template>
        </el-table-column>
        <el-table-column label="生效日期" min-width="110">
          <template #default="{ row }">{{ row.effectiveDate }}</template>
        </el-table-column>
        <el-table-column label="状态" min-width="96">
          <template #default="{ row }">
            <StatusTag type="feeStandardStatus" :value="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="90" fixed="right">
          <template #default="{ row }">
            <div class="billing-row-actions">
              <el-button link type="primary" size="small" :icon="Edit" @click="openEdit(row)">
                编辑
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="errorMessage ? '收费标准加载失败' : '暂无收费标准'"
            :hint="errorMessage ? '请点击上方重新加载，或稍后重试。' : '可为小区新增物业费或停车费标准，生效后将参与月度账单生成。'"
          >
            <el-button v-if="!errorMessage" type="primary" :icon="Plus" @click="openCreate">
              新增收费标准
            </el-button>
          </PageEmpty>
        </template>
      </el-table>
    </section>

    <!-- 新增 / 编辑 -->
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
              :disabled="isEdit"
              style="width: 100%"
            >
              <el-option
                v-for="item in communityOptions"
                :key="item.id"
                :label="item.name"
                :value="item.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="收费类型" prop="feeType">
            <el-select
              v-model="form.feeType"
              placeholder="请选择收费类型"
              :disabled="isEdit"
              style="width: 100%"
            >
              <el-option
                v-for="item in FEE_TYPE_OPTIONS"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item class="billing-span-2" label="标准名称" prop="name">
            <el-input v-model="form.name" placeholder="例如：物业服务费" maxlength="80" show-word-limit />
          </el-form-item>
          <el-form-item label="单价（元）" prop="unitPrice">
            <el-input-number
              v-model="form.unitPrice"
              :min="0.01"
              :max="99999999.99"
              :precision="2"
              :step="0.1"
              controls-position="right"
              placeholder="请输入单价"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="计费单位" prop="unit">
            <el-input v-model="form.unit" placeholder="例如：元/㎡·月" maxlength="30" show-word-limit />
          </el-form-item>
          <el-form-item label="生效日期" prop="effectiveDate">
            <el-date-picker
              v-model="form.effectiveDate"
              type="date"
              value-format="YYYY-MM-DD"
              format="YYYY-MM-DD"
              placeholder="请选择生效日期"
              :editable="false"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="状态" prop="status">
            <el-select v-model="form.status" placeholder="请选择状态" style="width: 100%">
              <el-option
                v-for="item in FEE_STANDARD_STATUS_OPTIONS"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </el-form-item>
        </div>
        <p class="billing-form-hint">
          编辑时小区与收费类型不可修改；同一小区同类型只允许存在一条标准，如提示冲突请直接编辑已有标准。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="submit">
          {{ isEdit ? '保存修改' : '确认新增' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>
