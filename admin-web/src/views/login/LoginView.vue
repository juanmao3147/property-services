<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  ArrowRight,
  ChatDotRound,
  CircleCloseFilled,
  DataAnalysis,
  Lock,
  Right,
  Tools,
  User,
  UserFilled,
  WarningFilled,
} from '@element-plus/icons-vue'
import BrandMark from '@/components/BrandMark.vue'
import { useAuthStore } from '@/stores/auth'
import { isApiError } from '@/api/http'

interface DemoAccount {
  key: 'admin' | 'staff1'
  role: string
  username: string
  password: string
  desc: string
}

const DEMO_PASSWORD = 'Prop@123'
const DEMO_ACCOUNTS: DemoAccount[] = [
  {
    key: 'admin',
    role: '系统管理员',
    username: 'admin',
    password: DEMO_PASSWORD,
    desc: '全平台管理 · 操作日志',
  },
  {
    key: 'staff1',
    role: '物业人员 · 张敏',
    username: 'staff1',
    password: DEMO_PASSWORD,
    desc: '工单 · 诉求 · 费用 · 公告',
  },
]

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const formRef = ref<FormInstance>()
const form = reactive({ username: '', password: '' })
const loading = ref(false)
const errorMessage = ref('')
const ownerBlocked = ref(false)

/** 当前表单内容是否与某个演示账号一致（用于高亮一键填充结果） */
const activeDemoKey = computed(
  () => DEMO_ACCOUNTS.find((item) => item.username === form.username.trim() && item.password === form.password)?.key ?? '',
)

const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码至少 6 位', trigger: 'blur' },
  ],
}

watch(
  () => [form.username, form.password],
  () => {
    if (errorMessage.value) errorMessage.value = ''
    if (ownerBlocked.value) ownerBlocked.value = false
  },
)

onMounted(() => {
  // 守卫清理仅 OWNER 会话后重定向到 /login?reason=owner
  if (route.query.reason === 'owner') {
    ownerBlocked.value = true
    errorMessage.value = '业主账号请使用微信小程序登录'
  }
})

function fillDemo(account: DemoAccount): void {
  form.username = account.username
  form.password = account.password
  errorMessage.value = ''
  ownerBlocked.value = false
  formRef.value?.clearValidate()
}

function handleOwnerHint(): void {
  ElMessage.info('业主请打开微信小程序「栖居物业」，使用业主账号登录办理报修、缴费与诉求。')
}

/** 仅接受站内绝对路径，避免开放重定向 */
function resolveRedirect(): string {
  const raw = route.query.redirect
  if (typeof raw !== 'string') return '/dashboard'
  if (!raw.startsWith('/') || raw.startsWith('//')) return '/dashboard'
  if (raw === '/login' || raw.startsWith('/login?')) return '/dashboard'
  return raw
}

async function handleSubmit(): Promise<void> {
  if (loading.value) return
  errorMessage.value = ''
  ownerBlocked.value = false

  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  try {
    const user = await auth.login({ username: form.username.trim(), password: form.password })

    // 任意角色都能调用登录接口，但管理端仅允许 STAFF / ADMIN 进入
    if (!auth.canAccessAdmin) {
      await auth.logout()
      ownerBlocked.value = true
      errorMessage.value = '业主账号请使用微信小程序登录'
      ElMessage.warning('业主账号请使用微信小程序登录')
      return
    }

    ElMessage.success(`欢迎回来，${user.realName || user.username}`)
    await router.replace(resolveRedirect())
  } catch (error) {
    errorMessage.value = isApiError(error) ? error.message : '登录失败，请检查网络后重试'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <!-- 左侧品牌展示 -->
    <section class="login-brand" aria-label="栖居物业便民服务平台介绍">
      <div class="login-brand__grid" aria-hidden="true"></div>
      <div class="login-brand__glow login-brand__glow--one" aria-hidden="true"></div>
      <div class="login-brand__glow login-brand__glow--two" aria-hidden="true"></div>
      <svg class="login-brand__rings" viewBox="0 0 420 420" fill="none" aria-hidden="true">
        <circle cx="330" cy="80" r="110" stroke="rgba(183,246,220,.14)" />
        <circle cx="330" cy="80" r="160" stroke="rgba(183,246,220,.09)" />
        <circle cx="330" cy="80" r="212" stroke="rgba(183,246,220,.055)" />
      </svg>

      <header class="login-brand__top">
        <div class="brand-lockup">
          <BrandMark :size="44" />
          <div class="brand-lockup__text">
            <strong>栖居物业</strong>
            <span>便民服务平台</span>
          </div>
        </div>
        <span class="login-brand__system">小区物业便民服务系统</span>
      </header>

      <div class="login-brand__hero">
        <span class="hero-pill"><i aria-hidden="true"></i>智慧社区 · 一站式物业服务</span>
        <h1>让每一次服务，<br /><em>都被认真回应。</em></h1>
        <p class="hero-lead">
          连接物业与业主的数字化服务中枢，<br />
          让报修、诉求、费用与公告，件件有回响、事事有迹循。
        </p>

        <ul class="hero-features">
          <li>
            <span class="hero-features__icon"><el-icon><Tools /></el-icon></span>
            <div>
              <strong>报修闭环</strong>
              <p>接单、派工、完工、评价全流程追踪</p>
            </div>
          </li>
          <li>
            <span class="hero-features__icon"><el-icon><ChatDotRound /></el-icon></span>
            <div>
              <strong>诉求督办</strong>
              <p>受理、反馈、办结与督办全程留痕</p>
            </div>
          </li>
          <li>
            <span class="hero-features__icon"><el-icon><DataAnalysis /></el-icon></span>
            <div>
              <strong>数据洞察</strong>
              <p>报修、诉求、费用、公告一屏统览</p>
            </div>
          </li>
        </ul>
      </div>

      <footer class="login-brand__foot">
        <span>© 2026 栖居物业 · 便民服务平台</span>
        <span>让社区服务更有温度</span>
      </footer>

      <svg class="login-brand__skyline" viewBox="0 0 520 230" fill="none" aria-hidden="true">
        <defs>
          <linearGradient id="login-skyline" x1="0" y1="0" x2="0" y2="230" gradientUnits="userSpaceOnUse">
            <stop stop-color="#b7f6dc" stop-opacity=".46" />
            <stop offset="1" stop-color="#b7f6dc" stop-opacity=".05" />
          </linearGradient>
        </defs>
        <g stroke="url(#login-skyline)" stroke-width="1.4">
          <path d="M40 230V126c0-7 5-12 12-12h62c7 0 12 5 12 12v104" />
          <path d="M52 114 78 92l26 22" />
          <path d="M148 230V92c0-6 5-11 11-11h56c6 0 11 5 11 11v138" />
          <path d="M148 116h78M148 146h78M148 176h78M148 206h78" opacity=".38" />
          <path d="M264 230V150c0-7 5-12 12-12h44c7 0 12 5 12 12v80" />
          <path d="M274 138 298 116l24 22" />
          <path d="M352 230V108c0-8 6-14 14-14h46c8 0 14 6 14 14v122" />
          <path d="M366 108V88c0-8 6-14 14-14h10c8 0 14 6 14 14v20" />
          <path d="M352 132h74M352 162h74M352 192h74" opacity=".38" />
        </g>
        <g fill="url(#login-skyline)">
          <rect x="62" y="136" width="10" height="12" rx="2" />
          <rect x="82" y="136" width="10" height="12" rx="2" />
          <rect x="62" y="162" width="10" height="12" rx="2" />
          <rect x="82" y="162" width="10" height="12" rx="2" />
          <rect x="164" y="124" width="10" height="12" rx="2" />
          <rect x="184" y="124" width="10" height="12" rx="2" />
          <rect x="164" y="154" width="10" height="12" rx="2" />
          <rect x="184" y="154" width="10" height="12" rx="2" />
          <rect x="366" y="142" width="10" height="12" rx="2" />
          <rect x="392" y="142" width="10" height="12" rx="2" />
          <rect x="366" y="172" width="10" height="12" rx="2" />
          <rect x="392" y="172" width="10" height="12" rx="2" />
        </g>
        <circle cx="470" cy="152" r="34" stroke="url(#login-skyline)" stroke-width="1.4" />
        <path
          d="M470 186v44M470 202l-18-14M470 212l16-13"
          stroke="url(#login-skyline)"
          stroke-width="1.4"
          stroke-linecap="round"
        />
      </svg>
    </section>

    <!-- 右侧登录表单 -->
    <section class="login-panel" aria-label="登录管理端">
      <div class="login-panel__mobile-brand">
        <BrandMark :size="36" />
        <div>
          <strong>栖居物业</strong>
          <span>便民服务平台</span>
        </div>
      </div>

      <div class="login-card">
        <div class="login-card__head">
          <span class="login-card__eyebrow">ADMIN CONSOLE</span>
          <h2>欢迎回来</h2>
          <p>登录小区物业便民服务系统管理端，开始今天的物业服务工作。</p>
        </div>

        <transition name="fade">
          <div v-if="ownerBlocked" class="login-alert login-alert--warning" role="alert">
            <span class="login-alert__icon"><el-icon><WarningFilled /></el-icon></span>
            <div>
              <strong>业主账号请使用微信小程序登录</strong>
              <p>
                管理端仅面向物业工作人员与系统管理员。请打开微信小程序「栖居物业」，使用业主账号办理报修、缴费与诉求。
              </p>
            </div>
          </div>
          <div v-else-if="errorMessage" class="login-alert login-alert--error" role="alert">
            <span class="login-alert__icon"><el-icon><CircleCloseFilled /></el-icon></span>
            <div>
              <strong>登录未成功</strong>
              <p>{{ errorMessage }}</p>
            </div>
          </div>
        </transition>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          class="login-form"
          @submit.prevent="handleSubmit"
        >
          <el-form-item label="用户名" prop="username">
            <el-input
              v-model="form.username"
              size="large"
              placeholder="请输入用户名"
              :prefix-icon="User"
              autocomplete="username"
              clearable
            />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              size="large"
              type="password"
              placeholder="请输入登录密码"
              :prefix-icon="Lock"
              autocomplete="current-password"
              show-password
            />
          </el-form-item>

          <el-button
            type="primary"
            size="large"
            native-type="submit"
            class="login-submit"
            :loading="loading"
          >
            {{ loading ? '正在登录…' : '登录管理端' }}
            <el-icon v-if="!loading" class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </el-form>

        <div class="demo-block">
          <div class="demo-block__head">
            <span>演示账号</span>
            <em>点击一键填充 · 密码统一为 {{ DEMO_PASSWORD }}</em>
          </div>
          <div class="demo-list">
            <button
              v-for="account in DEMO_ACCOUNTS"
              :key="account.key"
              type="button"
              class="demo-item"
              :class="[{ 'is-active': activeDemoKey === account.key }, `demo-item--${account.key}`]"
              @click="fillDemo(account)"
            >
              <span class="demo-item__avatar"><el-icon><UserFilled /></el-icon></span>
              <span class="demo-item__main">
                <span class="demo-item__title">
                  <strong>{{ account.role }}</strong>
                  <code>{{ account.username }}</code>
                </span>
                <span class="demo-item__desc">{{ account.desc }}</span>
              </span>
              <span class="demo-item__pwd">{{ account.password }}</span>
              <el-icon class="demo-item__arrow"><Right /></el-icon>
            </button>
          </div>
        </div>

        <div class="login-card__foot">
          <button type="button" class="owner-link" @click="handleOwnerHint">
            <el-icon><ChatDotRound /></el-icon>
            <span>业主账号？请使用微信小程序登录</span>
            <el-icon class="owner-link__arrow"><ArrowRight /></el-icon>
          </button>
        </div>
      </div>

      <p class="login-panel__copyright">© 2026 栖居物业 · 小区物业便民服务系统</p>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  display: grid;
  grid-template-columns: minmax(0, 1.06fr) minmax(480px, 0.94fr);
  min-height: 100vh;
  background: #f5f9f7;
}

/* ==========================================================================
   左侧品牌区
   ========================================================================== */
.login-brand {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 24px;
  min-height: 100vh;
  padding: 40px 56px 30px;
  overflow: hidden;
  color: #e8fbf3;
  background:
    radial-gradient(90% 62% at 0% 0%, rgba(47, 190, 143, 0.32), transparent 62%),
    linear-gradient(152deg, #0c4033 0%, #0a372b 42%, #062b22 100%);
}

.login-brand__grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(255, 255, 255, 0.045) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.045) 1px, transparent 1px);
  background-size: 44px 44px;
  mask-image: radial-gradient(95% 85% at 36% 28%, #000 8%, transparent 86%);
  pointer-events: none;
}

.login-brand__glow {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
}

.login-brand__glow--one {
  top: -170px;
  right: -130px;
  width: 500px;
  height: 500px;
  background: radial-gradient(circle, rgba(73, 220, 168, 0.3), transparent 66%);
}

.login-brand__glow--two {
  bottom: -230px;
  left: -150px;
  width: 560px;
  height: 560px;
  background: radial-gradient(circle, rgba(226, 162, 60, 0.13), transparent 68%);
}

.login-brand__rings {
  position: absolute;
  top: -70px;
  right: -80px;
  width: 430px;
  height: 430px;
  pointer-events: none;
}

.login-brand__top,
.login-brand__hero,
.login-brand__foot {
  position: relative;
  z-index: 2;
}

.login-brand__top {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.brand-lockup {
  display: flex;
  align-items: center;
  gap: 12px;
}

.brand-lockup__text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.brand-lockup__text strong {
  color: #ffffff;
  font-size: 19px;
  font-weight: 700;
  letter-spacing: 0.03em;
}

.brand-lockup__text span {
  margin-top: 3px;
  color: rgba(206, 242, 230, 0.66);
  font-size: 10.5px;
  letter-spacing: 0.22em;
}

.login-brand__system {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 6px 12px;
  border: 1px solid rgba(206, 242, 230, 0.18);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.05);
  color: rgba(224, 247, 238, 0.76);
  font-size: 11.5px;
  letter-spacing: 0.06em;
  white-space: nowrap;
  backdrop-filter: blur(8px);
}

.login-brand__hero {
  display: flex;
  flex: 1;
  flex-direction: column;
  justify-content: center;
  max-width: 600px;
  padding: 10px 0;
}

.hero-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  width: fit-content;
  padding: 6px 13px;
  border: 1px solid rgba(169, 244, 210, 0.22);
  border-radius: 999px;
  background: rgba(169, 244, 210, 0.09);
  color: #b9f5dd;
  font-size: 11.5px;
  letter-spacing: 0.08em;
}

.hero-pill i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #8ff1c8;
  box-shadow: 0 0 0 4px rgba(143, 241, 200, 0.14);
  animation: hero-pulse 2.6s ease-in-out infinite;
}

.login-brand__hero h1 {
  margin: 24px 0 0;
  color: #f3fdf9;
  font-size: clamp(36px, 4.2vw, 58px);
  font-weight: 700;
  letter-spacing: -0.025em;
  line-height: 1.28;
}

.login-brand__hero h1 em {
  color: transparent;
  font-style: normal;
  background: linear-gradient(94deg, #c3fbe4 0%, #86ecc2 52%, #5cdcae 100%);
  -webkit-background-clip: text;
  background-clip: text;
}

.hero-lead {
  max-width: 450px;
  margin: 22px 0 0;
  color: rgba(222, 246, 237, 0.72);
  font-size: 15px;
  line-height: 1.9;
}

.hero-features {
  display: flex;
  flex-direction: column;
  gap: 15px;
  margin-top: 36px;
}

.hero-features li {
  display: flex;
  align-items: center;
  gap: 13px;
}

.hero-features__icon {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border: 1px solid rgba(255, 255, 255, 0.11);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.065);
  color: #a9f4d2;
  font-size: 18px;
  backdrop-filter: blur(8px);
}

.hero-features strong {
  display: block;
  color: #f1fdf8;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.hero-features p {
  margin-top: 2px;
  color: rgba(215, 244, 233, 0.6);
  font-size: 12.5px;
  line-height: 1.55;
}

.login-brand__foot {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  color: rgba(205, 240, 228, 0.44);
  font-size: 11.5px;
  letter-spacing: 0.02em;
}

.login-brand__skyline {
  position: absolute;
  right: -34px;
  bottom: 28px;
  width: 470px;
  height: auto;
  opacity: 0.72;
  mask-image: linear-gradient(90deg, transparent 0%, #000 38%);
  pointer-events: none;
  z-index: 1;
}

/* ==========================================================================
   右侧登录区
   ========================================================================== */
.login-panel {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 36px 32px;
  overflow: hidden;
  background:
    radial-gradient(900px 520px at 100% 0%, rgba(43, 179, 136, 0.11), transparent 66%),
    radial-gradient(720px 480px at 0% 100%, rgba(226, 162, 60, 0.07), transparent 70%),
    #f5f9f7;
}

.login-panel::before {
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(15, 91, 70, 0.1) 1px, transparent 1px);
  background-size: 22px 22px;
  mask-image: linear-gradient(180deg, rgba(0, 0, 0, 0.55), transparent 58%);
  content: '';
  pointer-events: none;
  opacity: 0.5;
}

.login-panel > * {
  position: relative;
  z-index: 1;
}

.login-panel__mobile-brand {
  display: none;
}

.login-card {
  width: 100%;
  max-width: 448px;
  padding: 38px 38px 24px;
  border: 1px solid rgba(227, 236, 232, 0.9);
  border-radius: 28px;
  background: #ffffff;
  box-shadow:
    0 46px 90px -46px rgba(8, 56, 43, 0.32),
    0 6px 20px -12px rgba(8, 56, 43, 0.08);
}

.login-card__eyebrow {
  display: block;
  color: var(--c-brand-600);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.2em;
}

.login-card__head h2 {
  margin: 9px 0 0;
  color: var(--c-text);
  font-size: 29px;
  font-weight: 700;
  letter-spacing: -0.02em;
  line-height: 1.25;
}

.login-card__head p {
  margin: 8px 0 0;
  color: var(--c-text-secondary);
  font-size: 13px;
  line-height: 1.7;
}

.login-alert {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin-top: 18px;
  padding: 11px 12px;
  border: 1px solid transparent;
  border-radius: 12px;
  text-align: left;
}

.login-alert__icon {
  flex: none;
  margin-top: 1px;
  font-size: 16px;
}

.login-alert strong {
  display: block;
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1.5;
}

.login-alert p {
  margin-top: 2px;
  font-size: 11.5px;
  line-height: 1.65;
}

.login-alert--warning {
  border-color: #f2ddb7;
  background: #fff9ee;
  color: #8c5f15;
}

.login-alert--warning .login-alert__icon {
  color: #e2a23c;
}

.login-alert--warning p {
  color: #946d2a;
}

.login-alert--error {
  border-color: #f4d1ce;
  background: #fdf2f1;
  color: #a8433c;
}

.login-alert--error .login-alert__icon {
  color: var(--c-rose);
}

.login-alert--error p {
  color: #b45a53;
}

.login-form {
  margin-top: 22px;
}

.login-form :deep(.el-form-item) {
  margin-bottom: 17px;
}

.login-form :deep(.el-form-item__label) {
  height: auto;
  margin-bottom: 2px;
  padding-bottom: 4px;
  color: var(--c-text-secondary);
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1.4;
}

.login-form :deep(.el-input) {
  --el-input-height: 46px;
}

.login-form :deep(.el-input__wrapper) {
  padding: 1px 13px;
  border-radius: 12px;
  background: #fbfdfc;
  box-shadow: 0 0 0 1px var(--c-border) inset;
  transition:
    box-shadow 0.2s ease,
    background 0.2s ease;
}

.login-form :deep(.el-input__wrapper:hover) {
  background: #ffffff;
  box-shadow: 0 0 0 1px var(--c-border-strong) inset;
}

.login-form :deep(.el-input__wrapper.is-focus) {
  background: #ffffff;
  box-shadow:
    0 0 0 1px var(--c-brand-500) inset,
    0 0 0 3px rgba(43, 179, 136, 0.14);
}

.login-form :deep(.el-input__prefix) {
  color: var(--c-text-muted);
  font-size: 15px;
}

.login-form :deep(.el-input__inner) {
  font-size: 14px;
}

.login-submit {
  width: 100%;
  height: 47px;
  margin-top: 5px;
  border: none;
  border-radius: 13px;
  background: linear-gradient(100deg, #12a575 0%, #0c7f5d 100%);
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.05em;
  box-shadow: 0 16px 28px -16px rgba(12, 127, 93, 0.6);
}

.login-submit:hover,
.login-submit:focus {
  background: linear-gradient(100deg, #15b17e 0%, #0d8863 100%);
  box-shadow: 0 18px 32px -16px rgba(12, 127, 93, 0.7);
}

.login-submit:active {
  transform: translateY(1px);
}

.login-submit :deep(.el-icon) {
  font-size: 14px;
}

/* 演示账号 */
.demo-block {
  margin-top: 22px;
  padding-top: 17px;
  border-top: 1px dashed var(--c-border);
}

.demo-block__head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 4px 10px;
  margin-bottom: 9px;
}

.demo-block__head span {
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.demo-block__head em {
  color: var(--c-text-muted);
  font-size: 10.5px;
  font-style: normal;
}

.demo-list {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.demo-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 9px 11px;
  border: 1px solid var(--c-border);
  border-radius: 12px;
  background: #fbfdfc;
  text-align: left;
  transition:
    border-color 0.18s ease,
    background 0.18s ease,
    box-shadow 0.18s ease,
    transform 0.18s ease;
}

.demo-item:hover {
  border-color: var(--c-brand-300);
  background: var(--c-brand-50);
  transform: translateY(-1px);
}

.demo-item.is-active {
  border-color: var(--c-brand-400);
  background: var(--c-brand-50);
  box-shadow: 0 0 0 2px rgba(43, 179, 136, 0.12);
}

.demo-item__avatar {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  background: var(--c-brand-50);
  color: var(--c-brand-600);
  font-size: 15px;
}

.demo-item--staff1 .demo-item__avatar {
  background: var(--c-teal-soft);
  color: var(--c-teal);
}

.demo-item__main {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}

.demo-item__title {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.demo-item__title strong {
  color: var(--c-text);
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
}

.demo-item__title code {
  padding: 1px 5px;
  border-radius: 4px;
  background: #eef5f2;
  color: var(--c-text-secondary);
  font-family: var(--font-mono);
  font-size: 10px;
  line-height: 1.6;
}

.demo-item__desc {
  margin-top: 1px;
  overflow: hidden;
  color: var(--c-text-muted);
  font-size: 10.5px;
  line-height: 1.5;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.demo-item__pwd {
  flex: none;
  padding: 2px 6px;
  border-radius: 5px;
  background: #f1f6f4;
  color: var(--c-text-muted);
  font-family: var(--font-mono);
  font-size: 10px;
}

.demo-item__arrow {
  flex: none;
  color: var(--c-text-faint);
  font-size: 12px;
  transition: color 0.18s ease;
}

.demo-item:hover .demo-item__arrow,
.demo-item.is-active .demo-item__arrow {
  color: var(--c-brand-600);
}

.login-card__foot {
  margin-top: 17px;
  text-align: center;
}

.owner-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 8px;
  border-radius: 8px;
  color: var(--c-text-secondary);
  font-size: 11.5px;
  transition:
    color 0.18s ease,
    background 0.18s ease;
}

.owner-link:hover {
  background: var(--c-brand-50);
  color: var(--c-brand-600);
}

.owner-link__arrow {
  font-size: 10px;
}

.login-panel__copyright {
  margin-top: 20px;
  color: var(--c-text-muted);
  font-size: 11px;
  letter-spacing: 0.02em;
  text-align: center;
}

@keyframes hero-pulse {
  0%,
  100% {
    box-shadow: 0 0 0 4px rgba(143, 241, 200, 0.14);
  }
  50% {
    box-shadow: 0 0 0 7px rgba(143, 241, 200, 0.05);
  }
}

/* ==========================================================================
   响应式
   ========================================================================== */
@media (max-width: 1120px) {
  .login-brand {
    padding: 32px 36px 26px;
  }

  .login-brand__system {
    display: none;
  }

  .hero-lead br {
    display: none;
  }

  .login-panel {
    padding: 28px 24px;
  }
}

@media (max-width: 980px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .login-brand {
    display: none;
  }

  .login-panel {
    justify-content: flex-start;
    min-height: 100vh;
    padding: 34px 18px 26px;
  }

  .login-panel__mobile-brand {
    display: flex;
    align-items: center;
    gap: 10px;
    width: 100%;
    max-width: 448px;
    margin: 0 auto 18px;
    padding-left: 4px;
  }

  .login-panel__mobile-brand > div {
    display: flex;
    flex-direction: column;
    line-height: 1.25;
  }

  .login-panel__mobile-brand strong {
    color: var(--c-brand-900);
    font-size: 17px;
    font-weight: 700;
  }

  .login-panel__mobile-brand span {
    margin-top: 3px;
    color: var(--c-text-muted);
    font-size: 10px;
    letter-spacing: 0.18em;
  }
}

@media (max-width: 560px) {
  .login-panel {
    padding: 24px 14px 22px;
  }

  .login-card {
    padding: 28px 22px 20px;
    border-radius: 24px;
  }

  .login-card__head h2 {
    font-size: 26px;
  }

  .demo-block__head em {
    font-size: 10px;
  }

  .demo-item__pwd {
    display: none;
  }

  .login-panel__copyright {
    margin-top: 16px;
  }
}

@media (max-width: 370px) {
  .demo-item__desc {
    display: none;
  }
}

/* 视口较矮的桌面端：压缩品牌区留白，避免出现内部滚动 */
@media (min-width: 981px) and (max-height: 800px) {
  .login-brand {
    gap: 16px;
    padding-top: 28px;
    padding-bottom: 22px;
  }

  .login-brand__skyline {
    display: none;
  }

  .login-brand__hero h1 {
    margin-top: 16px;
    font-size: clamp(32px, 3.7vw, 44px);
  }

  .hero-lead {
    margin-top: 14px;
    line-height: 1.75;
  }

  .hero-features {
    gap: 10px;
    margin-top: 22px;
  }

  .login-card {
    padding-top: 30px;
    padding-bottom: 20px;
  }

  .login-submit {
    height: 44px;
  }
}
</style>
