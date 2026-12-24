<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Delete,
  EditPen,
  InfoFilled,
  Location,
  OfficeBuilding,
  Phone,
  Plus,
  Refresh,
  UserFilled,
} from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import { communityApi } from '@/api/community'
import { isApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import type { CommunityPayload, CommunityVO } from '@/types/community'
import { formatDateTime, formatNumber } from '@/utils/format'

/* -------------------------------------------------------------------------- */
/* 状态                                                                        */
/* -------------------------------------------------------------------------- */

interface CommunityForm {
  code: string
  name: string
  address: string
  propertyCompany: string
  contactPhone: string
}

function emptyForm(): CommunityForm {
  return { code: '', name: '', address: '', propertyCompany: '', contactPhone: '' }
}

const auth = useAuthStore()
/** 小区维护仅 ADMIN 可写；STAFF 进入页面只读。 */
const canManage = computed(() => auth.isAdmin)

const communities = ref<CommunityVO[]>([])
const loading = ref(false)
const errorText = ref('')

const totalBuildings = computed(() =>
  communities.value.reduce((sum, item) => sum + Number(item.buildingCount ?? 0), 0),
)
const totalRooms = computed(() =>
  communities.value.reduce((sum, item) => sum + Number(item.roomCount ?? 0), 0),
)

function errorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback
}

async function fetchList(): Promise<void> {
  loading.value = true
  errorText.value = ''
  try {
    communities.value = await communityApi.list({ silent: true })
  } catch (error) {
    errorText.value = errorMessage(error, '小区档案加载失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 新建 / 编辑                                                                 */
/* -------------------------------------------------------------------------- */

const dialogVisible = ref(false)
const editing = ref<CommunityVO | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive<CommunityForm>(emptyForm())

const isEdit = computed(() => editing.value !== null)
const dialogTitle = computed(() => (isEdit.value ? '编辑小区' : '新增小区'))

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

const formRules: FormRules<CommunityForm> = {
  code: [{ validator: requiredText('请输入小区编码', 32), trigger: 'blur' }],
  name: [{ validator: requiredText('请输入小区名称', 100), trigger: 'blur' }],
  address: [{ validator: requiredText('请输入小区地址', 255), trigger: 'blur' }],
  propertyCompany: [{ max: 100, message: '最多输入 100 个字符', trigger: 'blur' }],
  contactPhone: [{ max: 30, message: '最多输入 30 个字符', trigger: 'blur' }],
}

function clearValidation(): void {
  void nextTick(() => formRef.value?.clearValidate())
}

function openCreate(): void {
  if (!canManage.value) return
  editing.value = null
  Object.assign(form, emptyForm())
  dialogVisible.value = true
  clearValidation()
}

function openEdit(row: CommunityVO): void {
  if (!canManage.value) return
  editing.value = row
  Object.assign(form, {
    code: row.code,
    name: row.name,
    address: row.address ?? '',
    propertyCompany: row.propertyCompany ?? '',
    contactPhone: row.contactPhone ?? '',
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
  if (!canManage.value) {
    ElMessage.warning('仅系统管理员可维护小区档案')
    return
  }
  try {
    const valid = await formRef.value.validate()
    if (!valid) return
  } catch {
    return
  }
  const payload: CommunityPayload = {
    code: form.code.trim(),
    name: form.name.trim(),
    address: form.address.trim(),
    propertyCompany: form.propertyCompany.trim(),
    contactPhone: form.contactPhone.trim(),
  }
  saving.value = true
  try {
    if (editing.value) {
      await communityApi.update(editing.value.id, payload, { silent: true })
      ElMessage.success('小区信息已更新')
    } else {
      await communityApi.create(payload, { silent: true })
      ElMessage.success('小区已新增')
    }
    dialogVisible.value = false
    await fetchList()
  } catch (error) {
    ElMessage.error(errorMessage(error, '保存小区失败，请稍后重试'))
  } finally {
    saving.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 删除                                                                        */
/* -------------------------------------------------------------------------- */

const deletingId = ref<number | null>(null)

async function handleDelete(row: CommunityVO): Promise<void> {
  if (!canManage.value || deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确定删除小区「${row.name}」吗？删除后不可恢复；若小区下仍有楼栋将无法删除。`,
      '删除小区',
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
    await communityApi.remove(row.id, { silent: true })
    ElMessage.success(`小区「${row.name}」已删除`)
    await fetchList()
  } catch (error) {
    // 409（如：该小区下存在楼栋，无法删除）等后端中文提示原样展示
    ElMessage.error(errorMessage(error, '删除小区失败，请稍后重试'))
  } finally {
    deletingId.value = null
  }
}

onMounted(() => {
  void fetchList()
})
</script>

<template>
  <div class="community-page">
    <PageHeader
      eyebrow="基础信息"
      title="小区管理"
      description="维护小区基础档案与物业服务信息。离职/交接信息请及时更新；仅系统管理员可新增、编辑与删除。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="fetchList">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新增小区</el-button>
      </template>
    </PageHeader>

    <div v-if="!canManage" class="readonly-banner" role="status">
      <el-icon><InfoFilled /></el-icon>
      <span>当前账号为物业工作人员，仅可查看小区档案；新增、编辑与删除需系统管理员操作。</span>
    </div>

    <section class="panel" aria-label="小区档案">
      <header class="panel__head">
        <div>
          <h2 class="panel__title">
            <el-icon><OfficeBuilding /></el-icon>
            小区档案
          </h2>
          <p class="panel__sub">
            共 {{ formatNumber(communities.length) }} 个小区 · {{ formatNumber(totalBuildings) }} 栋楼 ·
            {{ formatNumber(totalRooms) }} 户房屋
          </p>
        </div>
        <el-tag :type="canManage ? 'success' : 'info'" effect="plain" round size="small">
          {{ canManage ? '管理员 · 可维护' : '只读' }}
        </el-tag>
      </header>

      <div v-if="errorText" class="load-alert" role="alert">
        <el-icon><InfoFilled /></el-icon>
        <span>小区档案加载失败：{{ errorText }}</span>
        <el-button link type="primary" :loading="loading" @click="fetchList">重试</el-button>
      </div>

      <div v-loading="loading" class="panel__body" element-loading-text="正在加载小区档案…">
        <PageEmpty
          v-if="!loading && communities.length === 0"
          :description="errorText ? '小区档案暂时无法加载' : '暂无小区档案'"
          :hint="
            errorText
              ? '请检查网络或后端服务后点击「重试」。'
              : canManage
                ? '点击右上角「新增小区」建立第一个小区档案。'
                : '请联系系统管理员新增小区档案。'
          "
          :image-size="96"
        >
          <el-button v-if="errorText" :icon="Refresh" :loading="loading" @click="fetchList">重试</el-button>
          <el-button v-else-if="canManage" type="primary" :icon="Plus" @click="openCreate">新增小区</el-button>
        </PageEmpty>

        <div v-else class="community-grid">
          <article v-for="item in communities" :key="item.id" class="community-card">
            <header class="community-card__head">
              <span class="community-card__mark" aria-hidden="true">
                <el-icon><OfficeBuilding /></el-icon>
              </span>
              <div class="community-card__heading">
                <h3 class="community-card__name">{{ item.name }}</h3>
                <p class="community-card__code">
                  <span>小区编码</span>
                  <code>{{ item.code }}</code>
                </p>
              </div>
            </header>

            <p class="community-card__address">
              <el-icon><Location /></el-icon>
              <span>{{ item.address || '暂未填写地址' }}</span>
            </p>

            <dl class="community-card__meta">
              <div>
                <dt><el-icon><UserFilled /></el-icon>物业公司</dt>
                <dd>{{ item.propertyCompany || '—' }}</dd>
              </div>
              <div>
                <dt><el-icon><Phone /></el-icon>服务电话</dt>
                <dd class="tabular-nums">{{ item.contactPhone || '—' }}</dd>
              </div>
            </dl>

            <div class="community-card__stats">
              <div class="stat">
                <span class="stat__value tabular-nums">{{ formatNumber(item.buildingCount ?? 0) }}</span>
                <span class="stat__label">楼栋数</span>
              </div>
              <span class="stat-divider" aria-hidden="true"></span>
              <div class="stat">
                <span class="stat__value tabular-nums">{{ formatNumber(item.roomCount ?? 0) }}</span>
                <span class="stat__label">房屋数</span>
              </div>
              <span class="stat-divider" aria-hidden="true"></span>
              <div class="stat stat--time">
                <span class="stat__value stat__value--time tabular-nums">
                  {{ formatDateTime(item.createdAt, 'YYYY-MM-DD') }}
                </span>
                <span class="stat__label">创建时间</span>
              </div>
            </div>

            <footer class="community-card__foot">
              <span class="community-card__updated">
                最近更新：{{ formatDateTime(item.updatedAt) }}
              </span>
              <div v-if="canManage" class="community-card__actions">
                <el-button size="small" :icon="EditPen" @click="openEdit(item)">编辑</el-button>
                <el-button
                  size="small"
                  type="danger"
                  plain
                  :icon="Delete"
                  :loading="deletingId === item.id"
                  :disabled="deletingId !== null && deletingId !== item.id"
                  @click="handleDelete(item)"
                >
                  删除
                </el-button>
              </div>
            </footer>
          </article>
        </div>
      </div>
    </section>

    <!-- 新增 / 编辑小区 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="640px"
      :close-on-click-modal="false"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      destroy-on-close
      @closed="handleDialogClosed"
    >
      <p class="dialog-tip">
        <el-icon><InfoFilled /></el-icon>
        <span>小区编码用于识别与对接，建议使用大写字母、数字；小区下有楼栋时无法删除。</span>
      </p>

      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" @submit.prevent>
        <div class="form-grid">
          <el-form-item label="小区编码" prop="code">
            <el-input v-model="form.code" placeholder="如 SUNSHINE" maxlength="32" show-word-limit clearable />
          </el-form-item>
          <el-form-item label="小区名称" prop="name">
            <el-input v-model="form.name" placeholder="如 阳光花园小区" maxlength="100" show-word-limit clearable />
          </el-form-item>
          <el-form-item label="小区地址" prop="address" class="form-grid__full">
            <el-input
              v-model="form.address"
              placeholder="请输入详细地址（省 / 市 / 区 / 街道门牌）"
              maxlength="255"
              show-word-limit
              clearable
            />
          </el-form-item>
          <el-form-item label="物业公司" prop="propertyCompany">
            <el-input
              v-model="form.propertyCompany"
              placeholder="请输入物业服务企业名称（选填）"
              maxlength="100"
              show-word-limit
              clearable
            />
          </el-form-item>
          <el-form-item label="服务电话" prop="contactPhone">
            <el-input
              v-model="form.contactPhone"
              placeholder="如 021-55500001（选填）"
              maxlength="30"
              show-word-limit
              clearable
            />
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
.community-page {
  min-width: 0;
}

.readonly-banner {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 14px;
  padding: 10px 14px;
  border: 1px solid var(--c-brand-100);
  border-radius: 12px;
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-size: 12.5px;
  line-height: 1.65;
}

.readonly-banner .el-icon {
  flex: none;
  margin-top: 2px;
}

.panel {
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

.panel__body {
  min-height: 260px;
  padding: 4px 20px 20px;
}

.load-alert {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 20px 12px;
  padding: 10px 14px;
  border: 1px solid #f3c9c6;
  border-radius: 12px;
  background: var(--c-rose-soft);
  color: #9a3d36;
  font-size: 12.5px;
  line-height: 1.6;
}

.load-alert .el-button {
  margin-left: auto;
  flex: none;
  font-size: 12.5px;
}

.community-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.community-card {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 18px 18px 14px;
  border: 1px solid var(--c-border);
  border-radius: 16px;
  background: var(--c-surface);
  box-shadow: var(--shadow-xs);
  transition:
    border-color var(--transition-base),
    box-shadow var(--transition-base);
}

.community-card:hover {
  border-color: var(--c-brand-200);
  box-shadow: var(--shadow-card-hover);
}

.community-card__head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.community-card__mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  flex: none;
  border-radius: 13px;
  background: linear-gradient(145deg, var(--c-brand-100), var(--c-brand-50));
  color: var(--c-brand-600);
  font-size: 21px;
}

.community-card__heading {
  min-width: 0;
}

.community-card__name {
  margin: 0;
  color: var(--c-text);
  font-size: 17px;
  font-weight: 700;
  line-height: 1.4;
  word-break: break-word;
}

.community-card__code {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 5px 0 0;
  color: var(--c-text-muted);
  font-size: 11.5px;
}

.community-card__code code {
  padding: 2px 7px;
  border-radius: 6px;
  background: var(--c-surface-tint);
  color: var(--c-brand-700);
  font-family: var(--font-mono);
  font-size: 11px;
  letter-spacing: 0.02em;
}

.community-card__address {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 0;
  padding: 10px 12px;
  border-radius: 11px;
  background: var(--c-surface-soft);
  color: var(--c-text-secondary);
  font-size: 12.5px;
  line-height: 1.65;
}

.community-card__address .el-icon {
  flex: none;
  margin-top: 2px;
  color: var(--c-brand-500);
}

.community-card__meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 16px;
  margin: 0;
}

.community-card__meta dt {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--c-text-muted);
  font-size: 11.5px;
}

.community-card__meta dt .el-icon {
  font-size: 12px;
}

.community-card__meta dd {
  margin: 4px 0 0;
  color: var(--c-text);
  font-size: 13px;
  font-weight: 500;
  line-height: 1.55;
  word-break: break-word;
}

.community-card__stats {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 12px 14px;
  border: 1px solid var(--c-border-light);
  border-radius: 12px;
  background: var(--c-surface-soft);
}

.stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 56px;
}

.stat--time {
  min-width: 0;
  margin-left: auto;
  text-align: right;
}

.stat__value {
  color: var(--c-brand-700);
  font-size: 20px;
  font-weight: 700;
  line-height: 1.2;
  letter-spacing: -0.01em;
}

.stat__value--time {
  color: var(--c-text-secondary);
  font-size: 13px;
  font-weight: 600;
  line-height: 1.6;
}

.stat__label {
  color: var(--c-text-muted);
  font-size: 11px;
}

.stat-divider {
  width: 1px;
  height: 26px;
  background: var(--c-border);
}

.community-card__foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: auto;
  padding-top: 12px;
  border-top: 1px dashed var(--c-border-light);
}

.community-card__updated {
  color: var(--c-text-muted);
  font-size: 11px;
}

.community-card__actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.community-card__actions :deep(.el-button + .el-button) {
  margin-left: 0;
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

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.dialog-footer :deep(.el-button + .el-button) {
  margin-left: 0;
}

@media (max-width: 1080px) {
  .community-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
