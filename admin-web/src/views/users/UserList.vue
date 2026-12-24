<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  EditPen,
  InfoFilled,
  Key,
  Plus,
  Refresh,
  RefreshLeft,
  Search,
  User,
} from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PageEmpty from '@/components/PageEmpty.vue'
import StatusTag from '@/components/StatusTag.vue'
import { userApi } from '@/api/users'
import { communityApi } from '@/api/community'
import { isApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import type { CommunityVO } from '@/types/community'
import type {
  ResetPasswordPayload,
  RoleVO,
  UserCreatePayload,
  UserQuery,
  UserUpdatePayload,
  UserVO,
} from '@/types/user'
import { USER_STATUS_OPTIONS } from '@/utils/labels'
import { formatDateTime, formatNumber, initialsOf } from '@/utils/format'

/* -------------------------------------------------------------------------- */
/* 类型与状态                                                                  */
/* -------------------------------------------------------------------------- */

interface UserFilter {
  keyword: string
  role?: string
  communityId?: number
  status?: number
}

interface UserForm {
  username: string
  password: string
  realName: string
  nickname: string
  phone: string
  email: string
  communityId?: number
  roleCodes: string[]
  status: number
}

interface ResetForm {
  newPassword: string
  confirmPassword: string
}

function emptyFilter(): UserFilter {
  return { keyword: '', role: undefined, communityId: undefined, status: undefined }
}

function emptyUserForm(): UserForm {
  return {
    username: '',
    password: '',
    realName: '',
    nickname: '',
    phone: '',
    email: '',
    communityId: undefined,
    roleCodes: ['OWNER'],
    status: 1,
  }
}

function emptyResetForm(): ResetForm {
  return { newPassword: '', confirmPassword: '' }
}

const auth = useAuthStore()
/** 用户 / 角色管理仅 ADMIN 可写；STAFF 只读（列表 + 选项）。 */
const canManage = computed(() => auth.isAdmin)

const filters = reactive<UserFilter>(emptyFilter())
const page = ref(1)
const size = ref(10)
const rows = ref<UserVO[]>([])
const total = ref(0)
const loading = ref(false)
const errorText = ref('')

const communities = ref<CommunityVO[]>([])
const communitiesLoading = ref(false)
const communityError = ref('')

const roles = ref<RoleVO[]>([])
const rolesLoading = ref(false)
const rolesError = ref('')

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
/* 列表加载                                                                    */
/* -------------------------------------------------------------------------- */

function buildQuery(): UserQuery {
  const query: UserQuery = { page: page.value, size: size.value }
  const keyword = filters.keyword.trim()
  if (keyword) query.keyword = keyword
  if (filters.role) query.role = filters.role
  const communityId = optionalNumber(filters.communityId)
  if (communityId !== undefined) query.communityId = communityId
  const status = optionalNumber(filters.status)
  if (status !== undefined) query.status = status
  return query
}

async function fetchUsers(): Promise<void> {
  const seq = ++requestSeq
  loading.value = true
  errorText.value = ''
  try {
    const result = await userApi.list(buildQuery(), { silent: true })
    if (seq !== requestSeq) return
    rows.value = result.list
    total.value = result.total
    const lastPage = Math.max(1, Math.ceil(result.total / size.value))
    if (page.value > lastPage) {
      page.value = lastPage
      if (result.total > 0) {
        void fetchUsers()
      }
    }
  } catch (error) {
    if (seq !== requestSeq) return
    errorText.value = errorMessage(error, '用户列表加载失败，请稍后重试')
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

async function loadRoles(): Promise<void> {
  rolesLoading.value = true
  rolesError.value = ''
  try {
    roles.value = await userApi.roles({ silent: true })
  } catch (error) {
    rolesError.value = errorMessage(error, '角色选项加载失败，请稍后重试')
  } finally {
    rolesLoading.value = false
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

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / size.value)))
const hasActiveFilters = computed(
  () =>
    filters.keyword.trim() !== '' ||
    Boolean(filters.role) ||
    optionalNumber(filters.communityId) !== undefined ||
    optionalNumber(filters.status) !== undefined,
)

const emptyDescription = computed(() => {
  if (errorText.value) return '用户列表暂时无法加载'
  return hasActiveFilters.value ? '没有符合条件的账号' : '暂无账号'
})

const emptyHint = computed(() => {
  if (errorText.value) return '请检查网络或后端服务后点击「重试」。'
  if (hasActiveFilters.value) return '可调整筛选条件，或点击「重置」查看全部账号。'
  return canManage.value
    ? '点击右上角「新增用户」，创建业主、物业人员或管理员账号。'
    : '当前暂无账号数据。'
})

function applyFilters(): void {
  page.value = 1
  void fetchUsers()
}

function resetFilters(): void {
  Object.assign(filters, emptyFilter())
  page.value = 1
  void fetchUsers()
}

function handlePageChange(nextPage: number): void {
  if (nextPage === page.value) return
  page.value = nextPage
  void fetchUsers()
}

function handleSizeChange(nextSize: number): void {
  if (nextSize === size.value) return
  size.value = nextSize
  page.value = 1
  void fetchUsers()
}

function retryReference(): void {
  if (rolesError.value) void loadRoles()
  if (communityError.value) void loadCommunities()
}

function reload(): void {
  void Promise.all([loadRoles(), loadCommunities(), fetchUsers()])
}

function roleLabelOf(code: string): string {
  return roles.value.find((role) => role.code === code)?.name ?? code
}

/* -------------------------------------------------------------------------- */
/* 新建 / 编辑用户                                                             */
/* -------------------------------------------------------------------------- */

const dialogVisible = ref(false)
const editing = ref<UserVO | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive<UserForm>(emptyUserForm())

const isEdit = computed(() => editing.value !== null)
const dialogTitle = computed(() => (isEdit.value ? '编辑用户' : '新增用户'))
const editingSelf = computed(() => isEdit.value && editing.value?.id === auth.user?.id)

const ownerNeedsCommunity = computed(
  () => form.roleCodes.includes('OWNER') && optionalNumber(form.communityId) === undefined,
)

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

function emailRule(_rule: unknown, value: unknown, callback: RuleCallback): void {
  const text = typeof value === 'string' ? value.trim() : ''
  if (!text) {
    callback()
    return
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(text)) {
    callback(new Error('邮箱格式不正确'))
    return
  }
  if (text.length > 100) {
    callback(new Error('最多输入 100 个字符'))
    return
  }
  callback()
}

function roleCodesRule(_rule: unknown, value: unknown, callback: RuleCallback): void {
  if (Array.isArray(value) && value.length > 0) {
    callback()
    return
  }
  callback(new Error('请至少选择一个角色'))
}

function passwordRule(_rule: unknown, value: unknown, callback: RuleCallback): void {
  const text = typeof value === 'string' ? value : ''
  if (!text) {
    callback(new Error('请输入初始密码'))
    return
  }
  if (text.length < 6 || text.length > 50) {
    callback(new Error('密码长度需为 6-50 位'))
    return
  }
  callback()
}

const formRules: FormRules<UserForm> = {
  username: [{ validator: requiredText('请输入用户名', 50), trigger: 'blur' }],
  password: [{ validator: passwordRule, trigger: 'blur' }],
  realName: [{ validator: requiredText('请输入真实姓名', 50), trigger: 'blur' }],
  nickname: [{ max: 50, message: '最多输入 50 个字符', trigger: 'blur' }],
  phone: [{ max: 20, message: '最多输入 20 个字符', trigger: 'blur' }],
  email: [{ validator: emailRule, trigger: 'blur' }],
  roleCodes: [{ validator: roleCodesRule, trigger: 'change' }],
  status: [{ required: true, message: '请选择账号状态', trigger: 'change' }],
}

function clearValidation(): void {
  void nextTick(() => formRef.value?.clearValidate())
}

function openCreate(): void {
  if (!canManage.value) return
  editing.value = null
  Object.assign(form, emptyUserForm(), {
    communityId: optionalNumber(filters.communityId),
    roleCodes: filters.role ? [filters.role] : ['OWNER'],
  })
  dialogVisible.value = true
  clearValidation()
}

function openEdit(row: UserVO): void {
  if (!canManage.value) return
  editing.value = row
  Object.assign(form, {
    username: row.username,
    password: '',
    realName: row.realName ?? '',
    nickname: row.nickname ?? '',
    phone: row.phone ?? '',
    email: row.email ?? '',
    communityId: row.communityId ?? undefined,
    roleCodes: [...row.roles],
    status: row.status ?? 1,
  })
  dialogVisible.value = true
  clearValidation()
}

function handleDialogClosed(): void {
  editing.value = null
  Object.assign(form, emptyUserForm())
}

async function submitForm(): Promise<void> {
  if (saving.value || !formRef.value) return
  if (!canManage.value) {
    ElMessage.warning('仅系统管理员可维护用户账号')
    return
  }
  try {
    const valid = await formRef.value.validate()
    if (!valid) return
  } catch {
    return
  }
  const communityId = optionalNumber(form.communityId)
  const roleCodes = [...form.roleCodes]
  saving.value = true
  try {
    if (editing.value) {
      const payload: UserUpdatePayload = {
        realName: form.realName.trim(),
        nickname: form.nickname.trim() || null,
        phone: form.phone.trim() || null,
        email: form.email.trim() || null,
        communityId: communityId ?? null,
        roleCodes,
        status: form.status,
      }
      await userApi.update(editing.value.id, payload, { silent: true })
      ElMessage.success('用户信息已更新')
      if (editing.value.id === auth.user?.id) {
        await auth.fetchMe().catch(() => undefined)
      }
      dialogVisible.value = false
      await fetchUsers()
    } else {
      const payload: UserCreatePayload = {
        username: form.username.trim(),
        password: form.password,
        realName: form.realName.trim(),
        nickname: form.nickname.trim() || null,
        phone: form.phone.trim() || null,
        email: form.email.trim() || null,
        communityId: communityId ?? null,
        roleCodes,
        status: form.status,
      }
      await userApi.create(payload, { silent: true })
      ElMessage.success('用户已创建')
      dialogVisible.value = false
      page.value = 1
      await fetchUsers()
    }
  } catch (error) {
    // 用户名重复 / 最后管理员 / 自身保护等后端中文提示原样展示
    ElMessage.error(errorMessage(error, '保存用户失败，请稍后重试'))
  } finally {
    saving.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 重置密码                                                                    */
/* -------------------------------------------------------------------------- */

const resetVisible = ref(false)
const resetTarget = ref<UserVO | null>(null)
const resetSaving = ref(false)
const resetFormRef = ref<FormInstance>()
const resetForm = reactive<ResetForm>(emptyResetForm())

function confirmPasswordRule(_rule: unknown, value: unknown, callback: RuleCallback): void {
  const text = typeof value === 'string' ? value : ''
  if (!text) {
    callback(new Error('请再次输入新密码'))
    return
  }
  if (text !== resetForm.newPassword) {
    callback(new Error('两次输入的密码不一致'))
    return
  }
  callback()
}

const resetRules: FormRules<ResetForm> = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 50, message: '密码长度需为 6-50 位', trigger: 'blur' },
  ],
  confirmPassword: [{ validator: confirmPasswordRule, trigger: 'blur' }],
}

function openReset(row: UserVO): void {
  if (!canManage.value) return
  resetTarget.value = row
  Object.assign(resetForm, emptyResetForm())
  resetVisible.value = true
  void nextTick(() => resetFormRef.value?.clearValidate())
}

function handleResetClosed(): void {
  resetTarget.value = null
  Object.assign(resetForm, emptyResetForm())
}

async function submitReset(): Promise<void> {
  if (resetSaving.value || !resetTarget.value || !resetFormRef.value) return
  try {
    const valid = await resetFormRef.value.validate()
    if (!valid) return
  } catch {
    return
  }
  const target = resetTarget.value
  resetSaving.value = true
  try {
    const payload: ResetPasswordPayload = { newPassword: resetForm.newPassword }
    await userApi.resetPassword(target.id, payload, { silent: true })
    ElMessage.success(`已为「${target.username}」重置密码`)
    resetVisible.value = false
  } catch (error) {
    ElMessage.error(errorMessage(error, '重置密码失败，请稍后重试'))
  } finally {
    resetSaving.value = false
  }
}

async function handleResetQuick(): Promise<void> {
  // resetVisible 的弹窗确认按钮（保留显式方法，便于键盘回车触发）
  await submitReset()
}

onMounted(() => {
  void Promise.all([loadRoles(), loadCommunities(), fetchUsers()])
})
</script>

<template>
  <div class="user-page">
    <PageHeader
      eyebrow="基础信息"
      title="住户与账号"
      description="统一管理业主、物业人员与管理员账号及角色授权。物业工作人员仅可查看列表；新增、编辑与重置密码需系统管理员操作。"
    >
      <template #actions>
        <el-button :icon="Refresh" :loading="loading" @click="reload">刷新</el-button>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新增用户</el-button>
      </template>
    </PageHeader>

    <div v-if="!canManage" class="readonly-banner" role="status">
      <el-icon><InfoFilled /></el-icon>
      <span>当前账号为物业工作人员，仅可查看住户与账号列表；新增用户、编辑资料、角色授权与重置密码需系统管理员操作。</span>
    </div>

    <p v-else class="page-note">
      <el-icon><InfoFilled /></el-icon>
      <span>
        账号可拥有多个角色；系统必须至少保留一名启用状态的管理员，且不能停用当前登录账号或移除自己的管理员角色。停用账号将无法登录。
      </span>
    </p>

    <!-- 筛选区 -->
    <section class="filter-bar" aria-label="账号筛选">
      <div class="filter-bar__main">
        <div class="filter-field">
          <label class="filter-field__label" for="user-keyword">关键字</label>
          <el-input
            id="user-keyword"
            v-model="filters.keyword"
            class="filter-control filter-control--keyword"
            placeholder="用户名 / 姓名 / 手机号"
            clearable
            :prefix-icon="Search"
            @keyup.enter="applyFilters"
            @clear="applyFilters"
          />
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="user-role">角色</label>
          <el-select
            id="user-role"
            v-model="filters.role"
            class="filter-control filter-control--role"
            placeholder="全部角色"
            clearable
            filterable
            :loading="rolesLoading"
            @change="applyFilters"
          >
            <el-option v-for="item in roles" :key="item.code" :label="item.name" :value="item.code" />
          </el-select>
        </div>
        <div class="filter-field">
          <label class="filter-field__label" for="user-community">小区</label>
          <el-select
            id="user-community"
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
          <label class="filter-field__label" for="user-status">状态</label>
          <el-select
            id="user-status"
            v-model="filters.status"
            class="filter-control filter-control--status"
            placeholder="全部状态"
            clearable
            @change="applyFilters"
          >
            <el-option
              v-for="item in USER_STATUS_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
      </div>
      <div class="filter-actions">
        <el-button type="primary" :icon="Search" :loading="loading" @click="applyFilters">查询</el-button>
        <el-button :icon="RefreshLeft" :disabled="!hasActiveFilters" @click="resetFilters">重置</el-button>
      </div>
    </section>

    <div v-if="rolesError || communityError" class="inline-alert" role="alert">
      <el-icon><InfoFilled /></el-icon>
      <span v-if="rolesError">角色选项加载失败：{{ rolesError }}</span>
      <span v-if="rolesError && communityError">；</span>
      <span v-if="communityError">小区选项加载失败：{{ communityError }}</span>
      <el-button link type="primary" :loading="rolesLoading || communitiesLoading" @click="retryReference">
        重试
      </el-button>
    </div>

    <!-- 列表 -->
    <section class="panel" aria-label="用户列表">
      <header class="panel__head">
        <div>
          <h2 class="panel__title">
            <el-icon><User /></el-icon>
            账号列表
          </h2>
          <p class="panel__sub">共 {{ formatNumber(total) }} 个账号，第 {{ page }} / {{ totalPages }} 页</p>
        </div>
        <div class="panel__head-right">
          <el-tag v-if="hasActiveFilters" type="info" effect="plain" round size="small">已应用筛选</el-tag>
          <el-tag v-if="!canManage" type="info" effect="plain" round size="small">只读</el-tag>
        </div>
      </header>

      <div v-if="errorText" class="load-alert" role="alert">
        <el-icon><InfoFilled /></el-icon>
        <span>用户列表加载失败：{{ errorText }}</span>
        <el-button link type="primary" :loading="loading" @click="fetchUsers">重试</el-button>
      </div>

      <div class="table-wrap">
        <el-table
          v-loading="loading"
          :data="rows"
          row-key="id"
          class="data-table"
          element-loading-text="正在加载账号…"
        >
          <el-table-column label="用户名" width="128">
            <template #default="{ row }">
              <div class="user-cell">
                <span class="user-avatar" aria-hidden="true">{{ initialsOf(row.realName || row.username) }}</span>
                <span class="cell-strong">{{ row.username }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="姓名 / 昵称" min-width="122">
            <template #default="{ row }">
              <div class="name-cell">
                <span class="name-cell__real">{{ row.realName || '—' }}</span>
                <span v-if="row.nickname" class="name-cell__nick">昵称：{{ row.nickname }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="手机号" width="122">
            <template #default="{ row }">
              <span v-if="row.phone" class="tabular-nums">{{ row.phone }}</span>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="角色" min-width="152">
            <template #default="{ row }">
              <div class="role-tags">
                <StatusTag
                  v-for="(role, index) in row.roles"
                  :key="role"
                  type="role"
                  :value="role"
                  :fallback="row.roleNames?.[index] ?? role"
                />
                <span v-if="!row.roles || row.roles.length === 0" class="muted">未分配</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="所属小区" min-width="112" show-overflow-tooltip>
            <template #default="{ row }">
              <span v-if="row.communityName">{{ row.communityName }}</span>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="82" align="center">
            <template #default="{ row }">
              <StatusTag type="userStatus" :value="row.status ?? 1" />
            </template>
          </el-table-column>
          <el-table-column label="最近登录" width="150">
            <template #default="{ row }">
              <span v-if="row.lastLoginAt" class="tabular-nums">{{ formatDateTime(row.lastLoginAt) }}</span>
              <span v-else class="muted">从未登录</span>
            </template>
          </el-table-column>
          <el-table-column v-if="canManage" label="操作" width="150" fixed="right">
            <template #default="{ row }">
              <div class="row-actions">
                <el-button link type="primary" size="small" :icon="EditPen" @click="openEdit(row)">编辑</el-button>
                <el-button link type="warning" size="small" :icon="Key" @click="openReset(row)">重置密码</el-button>
              </div>
            </template>
          </el-table-column>

          <template #empty>
            <PageEmpty :description="emptyDescription" :hint="emptyHint" :image-size="88">
              <el-button v-if="errorText" :icon="Refresh" :loading="loading" @click="fetchUsers">重试</el-button>
              <el-button v-else-if="hasActiveFilters" :icon="RefreshLeft" @click="resetFilters">重置筛选</el-button>
              <el-button v-else-if="canManage" type="primary" :icon="Plus" @click="openCreate">新增用户</el-button>
            </PageEmpty>
          </template>
        </el-table>
      </div>

      <div v-if="total > 0" class="pagination-row">
        <span class="pagination-summary">第 {{ page }} / {{ totalPages }} 页 · 共 {{ formatNumber(total) }} 个账号</span>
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

    <!-- 新增 / 编辑用户 -->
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
      <div class="dialog-tip">
        <el-icon><InfoFilled /></el-icon>
        <span v-if="isEdit">
          用户名创建后不可修改；密码请通过「重置密码」单独设置。系统须至少保留一名启用状态的管理员，不能停用当前登录账号或移除自己的管理员角色。
          <template v-if="editingSelf">当前正在编辑你自己的账号。</template>
        </span>
        <span v-else>
          用户名创建后不可修改。初始密码 6-50 位，请通过安全渠道告知用户；角色可多选，业主账号建议绑定所属小区。
        </span>
      </div>

      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" @submit.prevent>
        <div class="form-grid">
          <el-form-item
            label="用户名"
            prop="username"
            :class="{ 'form-grid__full': isEdit }"
          >
            <el-input
              v-model="form.username"
              placeholder="用于登录，如 owner4"
              maxlength="50"
              show-word-limit
              :disabled="isEdit"
              autocomplete="off"
              clearable
            />
            <p v-if="isEdit" class="field-hint">用户名不可修改（仅展示）。</p>
          </el-form-item>
          <el-form-item v-if="!isEdit" label="初始密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="6-50 位密码"
              maxlength="50"
              show-password
              autocomplete="new-password"
              clearable
            />
            <p class="field-hint">长度 6-50 位，请通过安全渠道告知用户。</p>
          </el-form-item>

          <el-form-item label="真实姓名" prop="realName">
            <el-input v-model="form.realName" placeholder="请输入真实姓名" maxlength="50" show-word-limit clearable />
          </el-form-item>
          <el-form-item label="昵称" prop="nickname">
            <el-input v-model="form.nickname" placeholder="选填，如 晨晨" maxlength="50" show-word-limit clearable />
          </el-form-item>
          <el-form-item label="手机号" prop="phone">
            <el-input
              v-model="form.phone"
              placeholder="选填，如 13800000011"
              maxlength="20"
              show-word-limit
              clearable
            />
          </el-form-item>
          <el-form-item label="邮箱" prop="email">
            <el-input
              v-model="form.email"
              placeholder="选填，如 owner4@demo.local"
              maxlength="100"
              show-word-limit
              clearable
            />
          </el-form-item>

          <el-form-item label="所属小区" prop="communityId">
            <el-select
              v-model="form.communityId"
              class="form-control"
              placeholder="不归属具体小区（选填）"
              clearable
              filterable
              :loading="communitiesLoading"
            >
              <el-option v-for="item in communities" :key="item.id" :label="item.name" :value="item.id" />
            </el-select>
            <p v-if="communityError" class="field-hint field-hint--error">
              小区选项加载失败：{{ communityError }}
              <el-button link type="primary" size="small" @click="loadCommunities">重试</el-button>
            </p>
            <p v-else-if="ownerNeedsCommunity" class="field-hint field-hint--warn">
              业主账号建议绑定所属小区，否则小程序无法查看小区公告与基金公示。
            </p>
            <p v-else class="field-hint">管理员 / 通用岗位可不选择小区。</p>
          </el-form-item>
          <el-form-item label="账号状态" prop="status">
            <el-radio-group v-model="form.status">
              <el-radio v-for="item in USER_STATUS_OPTIONS" :key="item.value" :value="item.value">
                {{ item.label }}
              </el-radio>
            </el-radio-group>
            <p class="field-hint">停用后该账号将无法登录管理端与小程序。</p>
          </el-form-item>

          <el-form-item label="角色（可多选）" prop="roleCodes" class="form-grid__full">
            <el-select
              v-model="form.roleCodes"
              class="form-control"
              multiple
              filterable
              collapse-tags
              collapse-tags-tooltip
              placeholder="请选择角色（至少一个）"
              :loading="rolesLoading"
            >
              <el-option
                v-for="item in roles"
                :key="item.code"
                :label="`${item.name} · ${item.code}`"
                :value="item.code"
              />
            </el-select>
            <p v-if="rolesError" class="field-hint field-hint--error">
              角色选项加载失败：{{ rolesError }}
              <el-button link type="primary" size="small" @click="loadRoles">重试</el-button>
            </p>
            <p v-else class="field-hint">
              已选：{{ form.roleCodes.length ? form.roleCodes.map(roleLabelOf).join('、') : '未选择角色' }}。
              ADMIN 拥有系统全部管理权限，请谨慎授予。
            </p>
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

    <!-- 重置密码 -->
    <el-dialog
      v-model="resetVisible"
      title="重置用户密码"
      width="480px"
      :close-on-click-modal="false"
      :close-on-press-escape="!resetSaving"
      :show-close="!resetSaving"
      destroy-on-close
      @closed="handleResetClosed"
    >
      <div v-if="resetTarget" class="reset-target">
        <span class="reset-target__avatar" aria-hidden="true">
          {{ initialsOf(resetTarget.realName || resetTarget.username) }}
        </span>
        <div class="reset-target__info">
          <p class="reset-target__name">
            {{ resetTarget.realName || resetTarget.username }}
            <span class="reset-target__username">@{{ resetTarget.username }}</span>
          </p>
          <p class="reset-target__meta">
            {{ resetTarget.roleNames?.join('、') || resetTarget.roles.map(roleLabelOf).join('、') || '未分配角色' }}
            <template v-if="resetTarget.communityName"> · {{ resetTarget.communityName }}</template>
          </p>
        </div>
      </div>

      <p class="dialog-tip dialog-tip--warn">
        <el-icon><InfoFilled /></el-icon>
        <span>
          {{ resetTarget?.id === auth.user?.id ? '你正在重置当前登录账号的密码，请妥善保管新密码。' : '重置后旧密码立即失效，请将新密码通过安全渠道告知用户，并提醒其尽快修改。' }}
        </span>
      </p>

      <el-form
        ref="resetFormRef"
        :model="resetForm"
        :rules="resetRules"
        label-position="top"
        @submit.prevent
      >
        <el-form-item label="新密码" prop="newPassword">
          <el-input
            v-model="resetForm.newPassword"
            type="password"
            placeholder="请输入 6-50 位新密码"
            maxlength="50"
            show-password
            autocomplete="new-password"
            @keyup.enter="handleResetQuick"
          />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input
            v-model="resetForm.confirmPassword"
            type="password"
            placeholder="请再次输入新密码"
            maxlength="50"
            show-password
            autocomplete="new-password"
            @keyup.enter="handleResetQuick"
          />
          <p class="field-hint">长度 6-50 位；两次输入需保持一致。</p>
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="resetSaving" @click="resetVisible = false">取消</el-button>
          <el-button type="primary" :loading="resetSaving" :disabled="resetSaving" @click="submitReset">
            确认重置
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.user-page {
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

.filter-control--keyword {
  width: 200px;
}

.filter-control--role {
  width: 144px;
}

.filter-control--community {
  width: 156px;
}

.filter-control--status {
  width: 108px;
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
  gap: 6px;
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

.user-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.user-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  flex: none;
  border-radius: 8px;
  background: var(--c-brand-50);
  color: var(--c-brand-600);
  font-size: 12px;
  font-weight: 600;
}

.cell-strong {
  color: var(--c-text);
  font-size: 13.5px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.name-cell__real {
  color: var(--c-text);
  font-size: 13px;
  font-weight: 500;
  line-height: 1.45;
}

.name-cell__nick {
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.4;
}

.role-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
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

.dialog-tip--warn {
  border-color: #f2ddb7;
  background: #fff9ee;
  color: #8c5f15;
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

.field-hint--warn {
  color: #9a6a1c;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.dialog-footer :deep(.el-button + .el-button) {
  margin-left: 0;
}

.reset-target {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px solid var(--c-border-light);
  border-radius: 12px;
  background: var(--c-surface-soft);
}

.reset-target__avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  flex: none;
  border-radius: 11px;
  background: var(--c-brand-50);
  color: var(--c-brand-600);
  font-size: 15px;
  font-weight: 600;
}

.reset-target__info {
  min-width: 0;
}

.reset-target__name {
  margin: 0;
  color: var(--c-text);
  font-size: 14px;
  font-weight: 600;
}

.reset-target__username {
  margin-left: 4px;
  color: var(--c-text-muted);
  font-size: 12px;
  font-weight: 400;
}

.reset-target__meta {
  margin: 3px 0 0;
  color: var(--c-text-muted);
  font-size: 11.5px;
}

@media (max-width: 720px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
