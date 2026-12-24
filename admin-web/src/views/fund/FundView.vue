<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { CircleCheck, Plus, Refresh, Search } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import { fundApi } from '@/api/fund'
import { isApiError } from '@/api/http'
import { communityApi } from '@/api/community'
import type { CommunityOption } from '@/types/community'
import type {
  BuildingFundVO,
  FundDepositVO,
  FundExpenditureVO,
  FundPublicVO,
  FundReconcileVO,
} from '@/types/fund'
import { formatClock, formatDateTime, formatMoney, toDateString } from '@/utils/format'

function today(): string {
  return toDateString(new Date())
}

/* -------------------------------------------------------------------------- */
/* 小区 / 楼栋筛选与公示总览                                                   */
/* -------------------------------------------------------------------------- */

const communityOptions = ref<CommunityOption[]>([])
const communitiesLoading = ref(false)
const communityId = ref<number | null>(null)
const selectedBuildingId = ref<number | null>(null)

const overview = ref<FundPublicVO | null>(null)
const overviewLoading = ref(false)
const overviewError = ref('')
const lastUpdatedAt = ref<Date | null>(null)
let overviewSeq = 0

const summary = computed(() => overview.value?.summary ?? null)
const buildingChoices = computed<BuildingFundVO[]>(() => overview.value?.buildings ?? [])
const selectedBuilding = computed<BuildingFundVO | null>(
  () => buildingChoices.value.find((item) => item.buildingId === selectedBuildingId.value) ?? null,
)
const selectedCommunityName = computed(
  () => communityOptions.value.find((item) => item.id === communityId.value)?.name ?? '',
)
const scopeLabel = computed(
  () => selectedBuilding.value?.buildingName || selectedCommunityName.value || '全部小区',
)

const checkWarning = computed<{ difference: number; checkedAt: string } | null>(() => {
  const reconciled = reconcileResult.value
  if (reconciled && !reconciled.balanced) {
    return { difference: reconciled.differenceTotal, checkedAt: reconciled.checkedAt }
  }
  const current = overview.value
  if (current && !current.summary.balanced) {
    return { difference: current.summary.difference, checkedAt: current.checkedAt }
  }
  return null
})

function buildFundParams(): { communityId?: number; buildingId?: number } {
  const params: { communityId?: number; buildingId?: number } = {}
  if (communityId.value) params.communityId = communityId.value
  if (selectedBuildingId.value) params.buildingId = selectedBuildingId.value
  return params
}

async function loadCommunities(): Promise<void> {
  communitiesLoading.value = true
  try {
    const list = await communityApi.list({ silent: true })
    communityOptions.value = (list ?? []).map((item) => ({ id: item.id, name: item.name }))
  } catch {
    // 小区下拉静默降级
  } finally {
    communitiesLoading.value = false
  }
}

async function loadOverview(): Promise<void> {
  const seq = ++overviewSeq
  overviewLoading.value = true
  overviewError.value = ''
  try {
    const data = await fundApi.public(buildFundParams(), { silent: true })
    if (seq !== overviewSeq) return
    overview.value = data
    lastUpdatedAt.value = new Date()
  } catch (error) {
    if (seq !== overviewSeq) return
    overviewError.value = isApiError(error) ? error.message : '大修基金数据加载失败，请稍后重试'
  } finally {
    if (seq === overviewSeq) overviewLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 缴存流水（分页）                                                            */
/* -------------------------------------------------------------------------- */

const depositKeyword = ref('')
const depositPage = ref(1)
const depositSize = ref(10)
const depositTotal = ref(0)
const depositRows = ref<FundDepositVO[]>([])
const depositListLoading = ref(false)
const depositListError = ref('')
let depositSeq = 0

async function loadDeposits(): Promise<void> {
  const seq = ++depositSeq
  depositListLoading.value = true
  depositListError.value = ''
  try {
    const params = {
      ...buildFundParams(),
      page: depositPage.value,
      size: depositSize.value,
      keyword: depositKeyword.value.trim() || undefined,
    }
    const result = await fundApi.deposits(params, { silent: true })
    if (seq !== depositSeq) return
    depositRows.value = result.list ?? []
    depositTotal.value = result.total ?? 0
    if (result.page) depositPage.value = result.page
  } catch (error) {
    if (seq !== depositSeq) return
    depositListError.value = isApiError(error) ? error.message : '缴存流水加载失败，请稍后重试'
  } finally {
    if (seq === depositSeq) depositListLoading.value = false
  }
}

function handleDepositSearch(): void {
  depositPage.value = 1
  void loadDeposits()
}

function handleDepositPage(next: number): void {
  depositPage.value = next
  void loadDeposits()
}

function handleDepositSize(next: number): void {
  depositSize.value = next
  depositPage.value = 1
  void loadDeposits()
}

/* -------------------------------------------------------------------------- */
/* 项目支出流水（分页）                                                        */
/* -------------------------------------------------------------------------- */

const expenditureKeyword = ref('')
const expenditurePage = ref(1)
const expenditureSize = ref(10)
const expenditureTotal = ref(0)
const expenditureRows = ref<FundExpenditureVO[]>([])
const expenditureLoading = ref(false)
const expenditureError = ref('')
let expenditureSeq = 0

async function loadExpenditures(): Promise<void> {
  const seq = ++expenditureSeq
  expenditureLoading.value = true
  expenditureError.value = ''
  try {
    const params = {
      ...buildFundParams(),
      page: expenditurePage.value,
      size: expenditureSize.value,
      keyword: expenditureKeyword.value.trim() || undefined,
    }
    const result = await fundApi.expenditures(params, { silent: true })
    if (seq !== expenditureSeq) return
    expenditureRows.value = result.list ?? []
    expenditureTotal.value = result.total ?? 0
    if (result.page) expenditurePage.value = result.page
  } catch (error) {
    if (seq !== expenditureSeq) return
    expenditureError.value = isApiError(error) ? error.message : '支出流水加载失败，请稍后重试'
  } finally {
    if (seq === expenditureSeq) expenditureLoading.value = false
  }
}

function handleExpenditureSearch(): void {
  expenditurePage.value = 1
  void loadExpenditures()
}

function handleExpenditurePage(next: number): void {
  expenditurePage.value = next
  void loadExpenditures()
}

function handleExpenditureSize(next: number): void {
  expenditureSize.value = next
  expenditurePage.value = 1
  void loadExpenditures()
}

/* -------------------------------------------------------------------------- */
/* 筛选联动                                                                    */
/* -------------------------------------------------------------------------- */

function reloadFlows(): void {
  depositPage.value = 1
  expenditurePage.value = 1
  void loadDeposits()
  void loadExpenditures()
}

function handleCommunityChange(): void {
  communityId.value = communityId.value ?? null
  selectedBuildingId.value = null
  reconcileResult.value = null
  void loadOverview()
  reloadFlows()
}

function clearBuildingFilter(): void {
  if (selectedBuildingId.value === null) return
  selectedBuildingId.value = null
  reconcileResult.value = null
  void loadOverview()
  reloadFlows()
}

function handleBuildingRowClick(row: BuildingFundVO): void {
  if (selectedBuildingId.value === row.buildingId) return
  selectedBuildingId.value = row.buildingId
  reconcileResult.value = null
  void loadOverview()
  reloadFlows()
}

function refreshAll(): void {
  if (!communityOptions.value.length) void loadCommunities()
  void loadOverview()
  void loadDeposits()
  void loadExpenditures()
}

function isBuildingActive(row: BuildingFundVO): boolean {
  return row.buildingId === selectedBuildingId.value
}

function buildingRowClass({ row }: { row: BuildingFundVO }): string {
  return isBuildingActive(row) ? 'fund-row--active' : ''
}

/* -------------------------------------------------------------------------- */
/* 登记缴存                                                                    */
/* -------------------------------------------------------------------------- */

const depositVisible = ref(false)
const depositFormRef = ref<FormInstance>()
const depositLoading = ref(false)
const depositError = ref('')
const depositForm = reactive({
  buildingId: null as number | null,
  depositorName: '',
  roomNo: '',
  amount: undefined as number | undefined,
  depositDate: today(),
  voucherNo: '',
  remark: '',
})
const depositRules: FormRules = {
  buildingId: [{ required: true, message: '请选择楼栋', trigger: 'change' }],
  depositorName: [
    { required: true, whitespace: true, message: '请输入缴存人', trigger: 'blur' },
    { max: 50, message: '缴存人不能超过 50 个字符', trigger: 'blur' },
  ],
  roomNo: [{ max: 30, message: '房号不能超过 30 个字符', trigger: 'blur' }],
  amount: [{ required: true, message: '请输入缴存金额', trigger: 'change' }],
  depositDate: [{ required: true, message: '请选择缴存日期', trigger: 'change' }],
  voucherNo: [{ max: 50, message: '凭证号不能超过 50 个字符', trigger: 'blur' }],
  remark: [{ max: 255, message: '备注不能超过 255 个字符', trigger: 'blur' }],
}

function actionErrorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

function openDeposit(): void {
  depositForm.buildingId = selectedBuildingId.value ?? (buildingChoices.value.length === 1 ? buildingChoices.value[0].buildingId : null)
  depositForm.depositorName = ''
  depositForm.roomNo = ''
  depositForm.amount = undefined
  depositForm.depositDate = today()
  depositForm.voucherNo = ''
  depositForm.remark = ''
  depositError.value = ''
  depositVisible.value = true
  depositFormRef.value?.clearValidate()
}

function resetDeposit(): void {
  depositError.value = ''
  depositFormRef.value?.clearValidate()
}

async function submitDeposit(): Promise<void> {
  if (depositLoading.value) return
  if (depositFormRef.value) {
    try {
      await depositFormRef.value.validate()
    } catch {
      return
    }
  }
  if (!depositForm.buildingId) {
    depositError.value = '请选择楼栋'
    return
  }
  const amount = Number(depositForm.amount)
  if (!Number.isFinite(amount) || amount <= 0) {
    depositError.value = '缴存金额必须大于 0'
    return
  }
  if (Number(amount.toFixed(2)) !== amount) {
    depositError.value = '缴存金额最多保留 2 位小数'
    return
  }
  depositLoading.value = true
  depositError.value = ''
  try {
    await fundApi.createDeposit(
      {
        buildingId: depositForm.buildingId,
        depositorName: depositForm.depositorName,
        roomNo: depositForm.roomNo || undefined,
        amount,
        depositDate: depositForm.depositDate,
        voucherNo: depositForm.voucherNo || undefined,
        remark: depositForm.remark || undefined,
      },
      { silent: true },
    )
    depositVisible.value = false
    ElMessage.success('大修基金缴存登记成功')
    await Promise.all([loadOverview(), loadDeposits()])
  } catch (error) {
    depositError.value = actionErrorMessage(error, '登记缴存失败，请稍后重试')
  } finally {
    depositLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 登记项目支出                                                                */
/* -------------------------------------------------------------------------- */

const expenseVisible = ref(false)
const expenseFormRef = ref<FormInstance>()
const expenseLoading = ref(false)
const expenseError = ref('')
const expenseForm = reactive({
  buildingId: null as number | null,
  projectName: '',
  amount: undefined as number | undefined,
  expenseDate: today(),
  supplier: '',
  description: '',
  voucherNo: '',
})
const expenseRules: FormRules = {
  buildingId: [{ required: true, message: '请选择楼栋', trigger: 'change' }],
  projectName: [
    { required: true, whitespace: true, message: '请输入项目名称', trigger: 'blur' },
    { max: 150, message: '项目名称不能超过 150 个字符', trigger: 'blur' },
  ],
  amount: [{ required: true, message: '请输入支出金额', trigger: 'change' }],
  expenseDate: [{ required: true, message: '请选择支出日期', trigger: 'change' }],
  supplier: [{ max: 150, message: '供应商不能超过 150 个字符', trigger: 'blur' }],
  description: [{ max: 500, message: '支出说明不能超过 500 个字符', trigger: 'blur' }],
  voucherNo: [{ max: 50, message: '凭证号不能超过 50 个字符', trigger: 'blur' }],
}

const expenseBuilding = computed<BuildingFundVO | null>(
  () => buildingChoices.value.find((item) => item.buildingId === expenseForm.buildingId) ?? null,
)
const expensePreview = computed(() => {
  const amount = Number(expenseForm.amount)
  if (!Number.isFinite(amount) || amount <= 0) return '—'
  return formatMoney(amount)
})

function openExpense(): void {
  expenseForm.buildingId = selectedBuildingId.value ?? (buildingChoices.value.length === 1 ? buildingChoices.value[0].buildingId : null)
  expenseForm.projectName = ''
  expenseForm.amount = undefined
  expenseForm.expenseDate = today()
  expenseForm.supplier = ''
  expenseForm.description = ''
  expenseForm.voucherNo = ''
  expenseError.value = ''
  expenseVisible.value = true
  expenseFormRef.value?.clearValidate()
}

function resetExpense(): void {
  expenseError.value = ''
  expenseFormRef.value?.clearValidate()
}

async function submitExpense(): Promise<void> {
  if (expenseLoading.value) return
  if (expenseFormRef.value) {
    try {
      await expenseFormRef.value.validate()
    } catch {
      return
    }
  }
  if (!expenseForm.buildingId) {
    expenseError.value = '请选择楼栋'
    return
  }
  const amount = Number(expenseForm.amount)
  if (!Number.isFinite(amount) || amount <= 0) {
    expenseError.value = '支出金额必须大于 0'
    return
  }
  if (Number(amount.toFixed(2)) !== amount) {
    expenseError.value = '支出金额最多保留 2 位小数'
    return
  }
  expenseLoading.value = true
  expenseError.value = ''
  try {
    await fundApi.createExpenditure(
      {
        buildingId: expenseForm.buildingId,
        projectName: expenseForm.projectName,
        amount,
        expenseDate: expenseForm.expenseDate,
        supplier: expenseForm.supplier || undefined,
        description: expenseForm.description || undefined,
        voucherNo: expenseForm.voucherNo || undefined,
      },
      { silent: true },
    )
    expenseVisible.value = false
    ElMessage.success('大修基金项目支出登记成功')
    await Promise.all([loadOverview(), loadExpenditures()])
  } catch (error) {
    expenseError.value = actionErrorMessage(error, '登记项目支出失败，请稍后重试')
    // 余额可能已变化：刷新总览，便于核对当前楼栋余额
    void loadOverview()
  } finally {
    expenseLoading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 重新对账                                                                    */
/* -------------------------------------------------------------------------- */

const reconcileLoading = ref(false)
const reconcileVisible = ref(false)
const reconcileResult = ref<FundReconcileVO | null>(null)

async function handleReconcile(): Promise<void> {
  if (reconcileLoading.value) return
  try {
    await ElMessageBox.confirm(
      `将重新汇总${communityId.value ? `「${selectedCommunityName.value || '当前小区'}」` : '全部小区'}各楼栋的缴存与支出流水，并与台账余额比对。对账仅做校验，不会自动修改台账。是否继续？`,
      '重新对账',
      { type: 'warning', confirmButtonText: '开始对账', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  reconcileLoading.value = true
  try {
    const result = await fundApi.reconcile(communityId.value ?? undefined, { silent: true })
    reconcileResult.value = result
    reconcileVisible.value = true
    await Promise.all([loadOverview(), loadDeposits(), loadExpenditures()])
  } catch (error) {
    ElMessage.error(actionErrorMessage(error, '重新对账失败，请稍后重试'))
  } finally {
    reconcileLoading.value = false
  }
}

onMounted(() => {
  void loadCommunities()
  void refreshAll()
})
</script>

<template>
  <div class="fund-page">
    <PageHeader
      eyebrow="物业业务"
      title="大修基金"
      description="按楼栋管理大修基金缴存、项目支出与余额台账；核心校验口径：缴存合计 − 支出合计 = 余额。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="overviewLoading || depositListLoading || expenditureLoading" @click="refreshAll">
          刷新
        </el-button>
        <el-button
          type="primary"
          :icon="CircleCheck"
          :loading="reconcileLoading"
          :disabled="reconcileLoading"
          @click="handleReconcile"
        >
          重新对账
        </el-button>
      </template>
    </PageHeader>

    <!-- 小区 / 楼栋筛选 -->
    <section class="fund-filter-card" aria-label="大修基金筛选">
      <div class="fund-filter-row">
        <div class="fund-field">
          <label class="fund-field__label" for="fund-community">小区</label>
          <el-select
            id="fund-community"
            v-model="communityId"
            placeholder="全部小区"
            clearable
            filterable
            :loading="communitiesLoading"
            style="width: 210px"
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
        <div class="fund-current">
          <span class="fund-current__label">当前统计范围</span>
          <el-tag
            v-if="selectedBuildingId !== null"
            type="success"
            effect="light"
            round
            closable
            @close="clearBuildingFilter"
          >
            {{ selectedBuilding?.buildingName || '所选楼栋' }}（点击楼栋可切换）
          </el-tag>
          <el-tag v-else type="info" effect="plain" round>{{ scopeLabel }}</el-tag>
        </div>
        <span class="fund-filter-note">
          点击下方楼栋行或「查看流水」可聚焦该楼栋的汇总与流水；公示口径与公开接口一致。
        </span>
        <span v-if="lastUpdatedAt" class="fund-updated">更新于 {{ formatClock(lastUpdatedAt) }}</span>
      </div>
    </section>

    <el-alert
      v-if="checkWarning"
      class="fund-alert"
      type="error"
      show-icon
      :closable="false"
      title="大修基金账实不平，请立即核对！"
      :description="`差额合计 ${formatMoney(checkWarning.difference)}（缴存合计 − 支出合计 − 余额），校验时间 ${formatDateTime(checkWarning.checkedAt, 'YYYY-MM-DD HH:mm:ss')}。系统不会自动改账，请逐笔核对流水与台账余额后人工处理。`"
    />

    <!-- 首次加载骨架 -->
    <section v-if="overviewLoading && !overview" class="fund-first-load" aria-busy="true" aria-label="正在加载大修基金数据">
      <el-skeleton :rows="5" animated />
    </section>

    <!-- 首次加载错误 -->
    <section v-else-if="overviewError && !overview" class="fund-first-error" role="alert">
      <el-alert
        type="error"
        show-icon
        :closable="false"
        :title="`大修基金数据加载失败：${overviewError}`"
        description="公示汇总来自 GET /api/fund/public。请确认后端服务可用后重试；流水列表仍可单独查看。"
      >
        <el-button type="primary" :icon="Refresh" :loading="overviewLoading" @click="loadOverview">
          重新加载
        </el-button>
      </el-alert>
    </section>

    <template v-if="overview && summary">
      <el-alert
        v-if="overviewError"
        class="fund-alert"
        type="warning"
        show-icon
        :closable="false"
        :title="`刷新失败：${overviewError}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadOverview">重试</el-button>
      </el-alert>

      <!-- KPI 卡片 -->
      <div class="fund-kpis" :class="{ 'is-loading': overviewLoading }" :aria-busy="overviewLoading">
        <article class="fund-kpi fund-kpi--deposit">
          <div class="fund-kpi__label">
            累计缴存
            <span class="fund-kpi__scope">{{ scopeLabel }}</span>
          </div>
          <div class="fund-kpi__value">{{ formatMoney(summary.depositTotal) }}</div>
          <div class="fund-kpi__sub">{{ summary.depositCount }} 笔缴存流水</div>
        </article>
        <article class="fund-kpi fund-kpi--expense">
          <div class="fund-kpi__label">
            累计支出
            <span class="fund-kpi__scope">{{ scopeLabel }}</span>
          </div>
          <div class="fund-kpi__value">{{ formatMoney(summary.expenditureTotal) }}</div>
          <div class="fund-kpi__sub">{{ summary.expenditureCount }} 笔项目支出</div>
        </article>
        <article class="fund-kpi fund-kpi--balance">
          <div class="fund-kpi__label">账面余额</div>
          <div class="fund-kpi__value">{{ formatMoney(summary.balance) }}</div>
          <div class="fund-kpi__sub">台账余额 = 缴存合计 − 支出合计</div>
        </article>
        <article class="fund-kpi fund-kpi--check" :class="{ 'is-unbalanced': !summary.balanced }">
          <div class="fund-kpi__label">
            平衡校验
            <el-tag :type="summary.balanced ? 'success' : 'danger'" effect="light" round size="small">
              {{ summary.balanced ? '账实平衡' : '账实不平' }}
            </el-tag>
          </div>
          <div class="fund-kpi__value fund-kpi__value--check">
            差额 {{ formatMoney(summary.difference) }}
          </div>
          <div class="fund-kpi__sub">缴存合计 − 支出合计 = 余额</div>
          <div class="fund-kpi__sub">
            校验时间：{{ formatDateTime(overview.checkedAt, 'YYYY-MM-DD HH:mm:ss') }}
          </div>
        </article>
      </div>

      <!-- 楼栋平衡表 -->
      <section class="fund-section" aria-label="楼栋大修基金平衡表">
        <header class="fund-section__head">
          <div>
            <h2 class="fund-section__title">楼栋基金台账与平衡校验</h2>
            <p class="fund-section__sub">
              {{ overview.buildings.length }} 栋 · 缴存合计 − 支出合计 = 余额；差额 = 缴存合计 − 支出合计 − 台账余额。点击楼栋行筛选下方流水。
            </p>
          </div>
          <span v-if="selectedBuildingId !== null" class="fund-section__meta">
            已选：{{ selectedBuilding?.communityName }} · {{ selectedBuilding?.buildingName }}
            <el-button link type="primary" size="small" @click="clearBuildingFilter">取消楼栋筛选</el-button>
          </span>
        </header>

        <el-table
          v-loading="overviewLoading && !!overview"
          element-loading-text="正在刷新基金总览…"
          :data="overview.buildings"
          row-key="buildingId"
          class="fund-table"
          :row-class-name="buildingRowClass"
          @row-click="handleBuildingRowClick"
        >
          <el-table-column label="楼栋" min-width="138">
            <template #default="{ row }">
              <div class="fund-cell-main">{{ row.buildingName }}</div>
              <div class="fund-cell-sub">缴存 {{ row.depositCount }} 笔 · 支出 {{ row.expenditureCount }} 笔</div>
            </template>
          </el-table-column>
          <el-table-column label="小区" min-width="120" show-overflow-tooltip>
            <template #default="{ row }">{{ row.communityName }}</template>
          </el-table-column>
          <el-table-column label="缴存合计" min-width="112" align="right">
            <template #default="{ row }">
              <span class="fund-amount">{{ formatMoney(row.depositTotal) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="支出合计" min-width="112" align="right">
            <template #default="{ row }">
              <span class="fund-amount">{{ formatMoney(row.expenditureTotal) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="余额" min-width="112" align="right">
            <template #default="{ row }">
              <span class="fund-amount fund-amount--strong">{{ formatMoney(row.balance) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="差额" min-width="96" align="right">
            <template #default="{ row }">
              <span :class="row.balanced ? 'fund-amount' : 'fund-amount fund-amount--danger'">
                {{ formatMoney(row.difference) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="平衡状态" min-width="96">
            <template #default="{ row }">
              <el-tag :type="row.balanced ? 'success' : 'danger'" effect="light" size="small" round>
                {{ row.balanced ? '平衡' : '不平衡' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="更新时间" min-width="140">
            <template #default="{ row }">
              <span class="fund-cell-muted">{{ formatDateTime(row.updatedAt, 'YYYY-MM-DD HH:mm') }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" min-width="100" fixed="right">
            <template #default="{ row }">
              <el-button
                link
                :type="isBuildingActive(row) ? 'success' : 'primary'"
                size="small"
                @click.stop="handleBuildingRowClick(row)"
              >
                {{ isBuildingActive(row) ? '已筛选' : '查看流水' }}
              </el-button>
            </template>
          </el-table-column>

          <template #empty>
            <PageEmpty description="暂无楼栋基金数据" hint="可切换小区或稍后刷新；楼栋台账在登记缴存/支出后生成。" />
          </template>
        </el-table>
      </section>
    </template>

    <!-- 缴存流水 -->
    <section class="fund-section" aria-label="大修基金缴存流水">
      <header class="fund-section__head">
        <div>
          <h2 class="fund-section__title">缴存流水</h2>
          <p class="fund-section__sub">
            共 {{ depositTotal }} 笔 · 按缴存日期倒序{{ selectedBuilding ? ` · 当前楼栋：${selectedBuilding.buildingName}` : '' }}
          </p>
        </div>
        <div class="fund-section__tools">
          <el-input
            v-model="depositKeyword"
            placeholder="缴存人 / 凭证号 / 房号"
            clearable
            :prefix-icon="Search"
            style="width: 220px"
            @keyup.enter="handleDepositSearch"
            @clear="handleDepositSearch"
          />
          <el-button type="primary" plain :icon="Search" @click="handleDepositSearch">查询</el-button>
          <el-button type="primary" :icon="Plus" @click="openDeposit">登记缴存</el-button>
        </div>
      </header>

      <el-alert
        v-if="depositListError"
        class="fund-inline-alert"
        type="error"
        show-icon
        :closable="false"
        :title="`缴存流水加载失败：${depositListError}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadDeposits">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="depositListLoading"
        element-loading-text="正在加载缴存流水…"
        :data="depositRows"
        row-key="id"
        stripe
        class="fund-table"
      >
        <el-table-column label="缴存日期" min-width="104">
          <template #default="{ row }">{{ row.depositDate }}</template>
        </el-table-column>
        <el-table-column label="缴存人" min-width="92">
          <template #default="{ row }">
            <span class="fund-cell-strong">{{ row.depositorName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="房号" min-width="90">
          <template #default="{ row }">{{ row.roomNo || '—' }}</template>
        </el-table-column>
        <el-table-column label="楼栋 / 小区" min-width="142">
          <template #default="{ row }">
            <div class="fund-cell-main">{{ row.buildingName }}</div>
            <div class="fund-cell-sub">{{ row.communityName }}</div>
          </template>
        </el-table-column>
        <el-table-column label="金额" min-width="112" align="right">
          <template #default="{ row }">
            <span class="fund-amount fund-amount--strong">{{ formatMoney(row.amount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="凭证号" min-width="118">
          <template #default="{ row }">
            <span :class="row.voucherNo ? 'fund-mono' : 'fund-cell-muted'">{{ row.voucherNo || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="备注" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="row.remark ? '' : 'fund-cell-muted'">{{ row.remark || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="登记人" min-width="88">
          <template #default="{ row }">{{ row.createdByName || '—' }}</template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="depositListError ? '缴存流水加载失败' : '暂无缴存流水'"
            :hint="depositListError ? '请点击上方重新加载，或稍后重试。' : '可调整小区、楼栋或关键字；点击「登记缴存」录入第一笔缴存。'"
          >
            <el-button v-if="!depositListError" type="primary" :icon="Plus" @click="openDeposit">
              登记缴存
            </el-button>
          </PageEmpty>
        </template>
      </el-table>

      <div v-if="depositTotal > 0" class="fund-pager">
        <span class="fund-pager__total">
          共 {{ depositTotal }} 条 · 第 {{ depositPage }} / {{ Math.max(1, Math.ceil(depositTotal / depositSize)) }} 页
        </span>
        <el-pagination
          :current-page="depositPage"
          :page-size="depositSize"
          :page-sizes="[10, 20, 50]"
          :total="depositTotal"
          layout="sizes, prev, pager, next, jumper"
          background
          @current-change="handleDepositPage"
          @size-change="handleDepositSize"
        />
      </div>
    </section>

    <!-- 项目支出流水 -->
    <section class="fund-section" aria-label="大修基金项目支出流水">
      <header class="fund-section__head">
        <div>
          <h2 class="fund-section__title">项目支出</h2>
          <p class="fund-section__sub">
            共 {{ expenditureTotal }} 笔 · 按支出日期倒序{{ selectedBuilding ? ` · 当前楼栋：${selectedBuilding.buildingName}` : '' }} · 支出不得超过楼栋当前余额
          </p>
        </div>
        <div class="fund-section__tools">
          <el-input
            v-model="expenditureKeyword"
            placeholder="项目名 / 供应商 / 凭证号"
            clearable
            :prefix-icon="Search"
            style="width: 230px"
            @keyup.enter="handleExpenditureSearch"
            @clear="handleExpenditureSearch"
          />
          <el-button type="primary" plain :icon="Search" @click="handleExpenditureSearch">查询</el-button>
          <el-button type="primary" :icon="Plus" @click="openExpense">登记项目支出</el-button>
        </div>
      </header>

      <el-alert
        v-if="expenditureError"
        class="fund-inline-alert"
        type="error"
        show-icon
        :closable="false"
        :title="`支出流水加载失败：${expenditureError}`"
      >
        <el-button size="small" :icon="Refresh" @click="loadExpenditures">重新加载</el-button>
      </el-alert>

      <el-table
        v-loading="expenditureLoading"
        element-loading-text="正在加载支出流水…"
        :data="expenditureRows"
        row-key="id"
        stripe
        class="fund-table"
      >
        <el-table-column label="支出日期" min-width="104">
          <template #default="{ row }">{{ row.expenseDate }}</template>
        </el-table-column>
        <el-table-column label="项目名称" min-width="196" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="fund-cell-strong">{{ row.projectName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="楼栋 / 小区" min-width="142">
          <template #default="{ row }">
            <div class="fund-cell-main">{{ row.buildingName }}</div>
            <div class="fund-cell-sub">{{ row.communityName }}</div>
          </template>
        </el-table-column>
        <el-table-column label="金额" min-width="112" align="right">
          <template #default="{ row }">
            <span class="fund-amount fund-amount--strong">{{ formatMoney(row.amount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="供应商" min-width="128" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="row.supplier ? '' : 'fund-cell-muted'">{{ row.supplier || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="说明" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="row.description ? '' : 'fund-cell-muted'">{{ row.description || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="凭证号" min-width="110">
          <template #default="{ row }">
            <span :class="row.voucherNo ? 'fund-mono' : 'fund-cell-muted'">{{ row.voucherNo || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="登记人" min-width="88">
          <template #default="{ row }">{{ row.createdByName || '—' }}</template>
        </el-table-column>

        <template #empty>
          <PageEmpty
            :description="expenditureError ? '支出流水加载失败' : '暂无项目支出'"
            :hint="expenditureError ? '请点击上方重新加载，或稍后重试。' : '可调整小区、楼栋或关键字；点击「登记项目支出」录入维修、更新、改造等项目支出。'"
          >
            <el-button v-if="!expenditureError" type="primary" :icon="Plus" @click="openExpense">
              登记项目支出
            </el-button>
          </PageEmpty>
        </template>
      </el-table>

      <div v-if="expenditureTotal > 0" class="fund-pager">
        <span class="fund-pager__total">
          共 {{ expenditureTotal }} 条 · 第 {{ expenditurePage }} / {{ Math.max(1, Math.ceil(expenditureTotal / expenditureSize)) }} 页
        </span>
        <el-pagination
          :current-page="expenditurePage"
          :page-size="expenditureSize"
          :page-sizes="[10, 20, 50]"
          :total="expenditureTotal"
          layout="sizes, prev, pager, next, jumper"
          background
          @current-change="handleExpenditurePage"
          @size-change="handleExpenditureSize"
        />
      </div>
    </section>

    <!-- 登记缴存 -->
    <el-dialog
      v-model="depositVisible"
      title="登记大修基金缴存"
      width="600px"
      :close-on-click-modal="false"
      @closed="resetDeposit"
    >
      <el-alert
        v-if="depositError"
        :title="depositError"
        type="error"
        :closable="false"
        show-icon
        class="fund-dialog-error"
      />
      <el-form
        ref="depositFormRef"
        :model="depositForm"
        :rules="depositRules"
        label-position="top"
        @submit.prevent="submitDeposit"
      >
        <div class="fund-form-grid">
          <el-form-item class="fund-span-2" label="楼栋" prop="buildingId">
            <el-select
              v-model="depositForm.buildingId"
              placeholder="请选择楼栋（小区由楼栋推导）"
              filterable
              :disabled="!buildingChoices.length"
              style="width: 100%"
            >
              <el-option
                v-for="item in buildingChoices"
                :key="item.buildingId"
                :label="`${item.communityName} · ${item.buildingName}`"
                :value="item.buildingId"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="缴存人" prop="depositorName">
            <el-input v-model="depositForm.depositorName" placeholder="例如：陈晨" maxlength="50" show-word-limit />
          </el-form-item>
          <el-form-item label="房号（选填）" prop="roomNo">
            <el-input v-model="depositForm.roomNo" placeholder="例如：1-101" maxlength="30" show-word-limit />
          </el-form-item>
          <el-form-item label="缴存金额（元）" prop="amount">
            <el-input-number
              v-model="depositForm.amount"
              :min="0.01"
              :max="999999999999.99"
              :precision="2"
              :step="100"
              controls-position="right"
              placeholder="请输入金额"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="缴存日期" prop="depositDate">
            <el-date-picker
              v-model="depositForm.depositDate"
              type="date"
              value-format="YYYY-MM-DD"
              format="YYYY-MM-DD"
              placeholder="请选择缴存日期"
              :editable="false"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="凭证号（选填）" prop="voucherNo">
            <el-input v-model="depositForm.voucherNo" placeholder="例如：FD-2026-010" maxlength="50" show-word-limit />
          </el-form-item>
          <el-form-item class="fund-span-2" label="备注（选填）" prop="remark">
            <el-input
              v-model="depositForm.remark"
              type="textarea"
              :rows="2"
              placeholder="例如：住宅专项维修资金续缴"
              maxlength="255"
              show-word-limit
            />
          </el-form-item>
        </div>
        <p class="fund-form-hint">
          金额必须大于 0 且最多两位小数，日期必填；登记成功后同步更新楼栋台账余额与流水，并记录操作审计。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="depositVisible = false">取消</el-button>
        <el-button type="primary" :loading="depositLoading" @click="submitDeposit">确认登记缴存</el-button>
      </template>
    </el-dialog>

    <!-- 登记项目支出 -->
    <el-dialog
      v-model="expenseVisible"
      title="登记大修基金项目支出"
      width="620px"
      :close-on-click-modal="false"
      @closed="resetExpense"
    >
      <el-alert
        v-if="expenseError"
        :title="expenseError"
        type="error"
        :closable="false"
        show-icon
        class="fund-dialog-error"
      />
      <div v-if="expenseBuilding" class="fund-dialog-summary">
        <span>楼栋：<b>{{ expenseBuilding.communityName }} · {{ expenseBuilding.buildingName }}</b></span>
        <span>当前余额：<b>{{ formatMoney(expenseBuilding.balance) }}</b></span>
        <span>本次支出：<b>{{ expensePreview }}</b></span>
      </div>
      <el-form
        ref="expenseFormRef"
        :model="expenseForm"
        :rules="expenseRules"
        label-position="top"
        @submit.prevent="submitExpense"
      >
        <div class="fund-form-grid">
          <el-form-item class="fund-span-2" label="楼栋" prop="buildingId">
            <el-select
              v-model="expenseForm.buildingId"
              placeholder="请选择楼栋（小区由楼栋推导）"
              filterable
              :disabled="!buildingChoices.length"
              style="width: 100%"
            >
              <el-option
                v-for="item in buildingChoices"
                :key="item.buildingId"
                :label="`${item.communityName} · ${item.buildingName}`"
                :value="item.buildingId"
              />
            </el-select>
          </el-form-item>
          <el-form-item class="fund-span-2" label="项目名称" prop="projectName">
            <el-input
              v-model="expenseForm.projectName"
              placeholder="例如：1号楼电梯钢丝绳更换及年检"
              maxlength="150"
              show-word-limit
            />
          </el-form-item>
          <el-form-item label="支出金额（元）" prop="amount">
            <el-input-number
              v-model="expenseForm.amount"
              :min="0.01"
              :max="999999999999.99"
              :precision="2"
              :step="100"
              controls-position="right"
              placeholder="请输入金额"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="支出日期" prop="expenseDate">
            <el-date-picker
              v-model="expenseForm.expenseDate"
              type="date"
              value-format="YYYY-MM-DD"
              format="YYYY-MM-DD"
              placeholder="请选择支出日期"
              :editable="false"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="供应商（选填）" prop="supplier">
            <el-input v-model="expenseForm.supplier" placeholder="例如：上海恒安电梯工程有限公司" maxlength="150" show-word-limit />
          </el-form-item>
          <el-form-item label="凭证号（选填）" prop="voucherNo">
            <el-input v-model="expenseForm.voucherNo" placeholder="例如：FE-2026-010" maxlength="50" show-word-limit />
          </el-form-item>
          <el-form-item class="fund-span-2" label="支出说明（选填）" prop="description">
            <el-input
              v-model="expenseForm.description"
              type="textarea"
              :rows="3"
              placeholder="请说明支出用途、施工内容与验收情况。"
              maxlength="500"
              show-word-limit
            />
          </el-form-item>
        </div>
        <p class="fund-form-hint">
          支出金额不得超过所选楼栋的当前余额；余额不足时后端将返回 409「大修基金余额不足」，请核对后调整金额。
          登记成功后同步扣减台账余额并记录操作审计。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="expenseVisible = false">取消</el-button>
        <el-button type="primary" :loading="expenseLoading" @click="submitExpense">确认登记支出</el-button>
      </template>
    </el-dialog>

    <!-- 对账结果 -->
    <el-dialog v-model="reconcileVisible" title="大修基金对账结果" width="820px">
      <template v-if="reconcileResult">
        <el-alert
          v-if="!reconcileResult.balanced"
          type="error"
          show-icon
          :closable="false"
          class="fund-recon-alert"
          title="对账发现账实不平！"
          :description="`差额合计 ${formatMoney(reconcileResult.differenceTotal)}。系统仅做校验，不会自动修改台账，请核对流水与台账余额后人工处理。`"
        />
        <el-alert
          v-else
          type="success"
          show-icon
          :closable="false"
          class="fund-recon-alert"
          title="对账通过：各楼栋缴存合计 − 支出合计 = 余额"
          description="本次对账未发现差异，台账余额与流水汇总一致。"
        />

        <div class="fund-recon-stats">
          <div class="fund-recon-stat">
            <span>对账结果（balanced）</span>
            <b :class="reconcileResult.balanced ? 'is-ok' : 'is-bad'">
              {{ reconcileResult.balanced ? '平衡' : '不平衡' }}
            </b>
          </div>
          <div class="fund-recon-stat">
            <span>差额合计（differenceTotal）</span>
            <b :class="reconcileResult.balanced ? '' : 'is-bad'">
              {{ formatMoney(reconcileResult.differenceTotal) }}
            </b>
          </div>
          <div class="fund-recon-stat">
            <span>检查时间（checkedAt）</span>
            <b class="fund-recon-time">{{ formatDateTime(reconcileResult.checkedAt, 'YYYY-MM-DD HH:mm:ss') }}</b>
          </div>
        </div>

        <el-table :data="reconcileResult.buildings" row-key="buildingId" class="fund-table" max-height="360">
          <el-table-column label="楼栋 / 小区" min-width="160">
            <template #default="{ row }">
              <div class="fund-cell-main">{{ row.buildingName }}</div>
              <div class="fund-cell-sub">{{ row.communityName }}</div>
            </template>
          </el-table-column>
          <el-table-column label="缴存合计" min-width="112" align="right">
            <template #default="{ row }">{{ formatMoney(row.depositTotal) }}</template>
          </el-table-column>
          <el-table-column label="支出合计" min-width="112" align="right">
            <template #default="{ row }">{{ formatMoney(row.expenditureTotal) }}</template>
          </el-table-column>
          <el-table-column label="余额" min-width="112" align="right">
            <template #default="{ row }">{{ formatMoney(row.balance) }}</template>
          </el-table-column>
          <el-table-column label="差额" min-width="100" align="right">
            <template #default="{ row }">
              <span :class="row.balanced ? '' : 'fund-amount--danger'">{{ formatMoney(row.difference) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="平衡状态" min-width="92">
            <template #default="{ row }">
              <el-tag :type="row.balanced ? 'success' : 'danger'" size="small" round effect="light">
                {{ row.balanced ? '平衡' : '不平衡' }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
        <p class="fund-recon-hint">
          本次对账范围：{{ communityId ? selectedCommunityName || '当前小区' : '全部小区' }}；对账结果已同步刷新页面上的汇总与楼栋平衡状态。
        </p>
      </template>
      <template #footer>
        <el-button type="primary" @click="reconcileVisible = false">知道了</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.fund-page {
  min-width: 0;
}

/* 筛选 */
.fund-filter-card {
  padding: 14px 16px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.fund-filter-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 10px 18px;
}

.fund-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.fund-field__label {
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
}

.fund-current {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 32px;
  padding-bottom: 2px;
}

.fund-current__label {
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
}

.fund-filter-note {
  flex: 1 1 240px;
  align-self: center;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.6;
}

.fund-updated {
  align-self: center;
  color: var(--c-text-muted);
  font-size: 11.5px;
  white-space: nowrap;
}

.fund-alert {
  margin-top: 12px;
  border-radius: var(--radius-md);
}

/* 首次加载 */
.fund-first-load,
.fund-first-error {
  margin-top: 14px;
  padding: 18px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

/* KPI */
.fund-kpis {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin-top: 14px;
  transition: opacity 0.2s ease;
}

.fund-kpis.is-loading {
  opacity: 0.72;
}

.fund-kpi {
  position: relative;
  overflow: hidden;
  padding: 16px 16px 14px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.fund-kpi::before {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 3px;
  background: var(--c-brand-400);
  content: '';
}

.fund-kpi--expense::before {
  background: var(--c-amber);
}

.fund-kpi--balance::before {
  background: var(--c-teal);
}

.fund-kpi--check::before {
  background: var(--c-cyan);
}

.fund-kpi--check.is-unbalanced {
  border-color: rgba(217, 93, 85, 0.45);
  background: #fffafa;
}

.fund-kpi--check.is-unbalanced::before {
  background: var(--c-danger);
}

.fund-kpi__label {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
}

.fund-kpi__scope {
  padding: 1px 7px;
  border-radius: var(--radius-pill);
  background: var(--c-surface-soft);
  color: var(--c-text-muted);
  font-size: 10.5px;
  font-weight: 500;
}

.fund-kpi__value {
  margin-top: 8px;
  color: var(--c-text);
  font-size: clamp(20px, 1.9vw, 26px);
  font-weight: 700;
  letter-spacing: -0.02em;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
  word-break: break-all;
}

.fund-kpi__value--check {
  font-size: clamp(17px, 1.5vw, 21px);
}

.fund-kpi__sub {
  margin-top: 6px;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.55;
}

.fund-kpi__sub + .fund-kpi__sub {
  margin-top: 2px;
}

/* 卡片区块 */
.fund-section {
  margin-top: 14px;
  overflow: hidden;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.fund-section__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  padding: 15px 18px 12px;
}

.fund-section__title {
  margin: 0;
  color: var(--c-text);
  font-size: 15px;
  font-weight: 650;
}

.fund-section__sub {
  margin: 5px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.6;
}

.fund-section__meta {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  color: var(--c-text-secondary);
  font-size: 12px;
}

.fund-section__tools {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.fund-inline-alert {
  width: calc(100% - 32px);
  margin: 0 16px 12px;
}

.fund-table {
  width: 100%;
}

.fund-table :deep(.el-table__row) {
  cursor: pointer;
}

.fund-table :deep(.fund-row--active > td.el-table__cell) {
  background: var(--c-brand-50) !important;
}

.fund-table :deep(.fund-row--active > td.el-table__cell:first-child) {
  box-shadow: inset 3px 0 0 var(--c-brand-500);
}

.fund-cell-main {
  color: var(--c-text);
  font-size: 13px;
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.fund-cell-strong {
  color: var(--c-text);
  font-weight: 600;
}

.fund-cell-sub {
  margin-top: 3px;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.fund-cell-muted {
  color: var(--c-text-muted);
  font-size: 12px;
}

.fund-amount {
  color: var(--c-text);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.fund-amount--strong {
  font-weight: 650;
}

.fund-amount--danger {
  color: var(--c-danger);
  font-weight: 650;
}

.fund-mono {
  color: var(--c-text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
}

.fund-pager {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 14px;
  padding: 12px 18px 16px;
}

.fund-pager__total {
  margin-right: auto;
  color: var(--c-text-muted);
  font-size: 12px;
}

/* 对话框 */
.fund-dialog-error {
  margin-bottom: 12px;
  border-radius: var(--radius-sm);
}

.fund-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 14px;
}

.fund-form-grid .fund-span-2 {
  grid-column: span 2;
}

.fund-form-hint {
  margin: 2px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.7;
}

.fund-dialog-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 18px;
  margin-bottom: 14px;
  padding: 10px 12px;
  border: 1px solid var(--c-border-light);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
  color: var(--c-text-secondary);
  font-size: 12.5px;
}

.fund-dialog-summary b {
  color: var(--c-text);
  font-weight: 650;
}

.fund-recon-alert {
  margin-bottom: 14px;
  border-radius: var(--radius-md);
}

.fund-recon-stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 14px;
}

.fund-recon-stat {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border: 1px solid var(--c-border-light);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
}

.fund-recon-stat span {
  color: var(--c-text-muted);
  font-size: 11.5px;
}

.fund-recon-stat b {
  color: var(--c-text);
  font-size: 17px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.fund-recon-stat b.is-ok {
  color: var(--c-success);
}

.fund-recon-stat b.is-bad {
  color: var(--c-danger);
}

.fund-recon-stat b.fund-recon-time {
  font-size: 13px;
  font-weight: 600;
}

.fund-recon-hint {
  margin: 12px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.7;
}

@media (max-width: 1180px) {
  .fund-kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .fund-kpis,
  .fund-recon-stats {
    grid-template-columns: 1fr;
  }

  .fund-form-grid {
    grid-template-columns: 1fr;
  }

  .fund-form-grid .fund-span-2 {
    grid-column: span 1;
  }
}
</style>
