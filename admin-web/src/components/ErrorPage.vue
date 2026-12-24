<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { Back, House } from '@element-plus/icons-vue'
import BrandMark from '@/components/BrandMark.vue'
import { useAuthStore } from '@/stores/auth'

const props = defineProps<{
  code: string
  title: string
  description: string
  hint?: string
}>()

const router = useRouter()
const auth = useAuthStore()

const brandTarget = computed(() => (auth.isLoggedIn ? '/dashboard' : '/login'))
const homeLabel = computed(() => (auth.isLoggedIn ? '返回数据看板' : '前往登录'))
const homePath = computed(() => (auth.isLoggedIn ? '/dashboard' : '/login'))
const eyebrow = computed(() => (props.code === '403' ? 'ACCESS DENIED' : 'PAGE NOT FOUND'))

function goHome(): void {
  void router.replace(homePath.value)
}

function goBack(): void {
  if (window.history.length > 1) router.back()
  else goHome()
}
</script>

<template>
  <div class="error-page">
    <div class="error-page__bg" aria-hidden="true">
      <span class="error-page__grid"></span>
      <span class="error-page__glow error-page__glow--one"></span>
      <span class="error-page__glow error-page__glow--two"></span>
    </div>

    <header class="error-page__top">
      <router-link :to="brandTarget" class="error-brand">
        <BrandMark :size="38" />
        <span class="error-brand__text">
          <strong>栖居物业</strong>
          <small>便民服务平台</small>
        </span>
      </router-link>
      <span class="error-page__top-note">小区物业便民服务系统 · 管理端</span>
    </header>

    <main class="error-page__main">
      <div class="error-code" aria-hidden="true">
        <span>{{ code }}</span>
        <i></i>
      </div>

      <div class="error-copy">
        <span class="error-copy__eyebrow">{{ eyebrow }}</span>
        <h1>{{ title }}</h1>
        <p class="error-copy__desc">{{ description }}</p>
        <p v-if="hint" class="error-copy__hint">{{ hint }}</p>
        <div class="error-copy__actions">
          <el-button type="primary" size="large" @click="goHome">
            <el-icon><House /></el-icon>
            <span>{{ homeLabel }}</span>
          </el-button>
          <el-button size="large" @click="goBack">
            <el-icon><Back /></el-icon>
            <span>返回上一页</span>
          </el-button>
        </div>
      </div>
    </main>

    <footer class="error-page__foot">
      <span>© 2026 栖居物业 · 便民服务平台</span>
      <span>让每一次服务，都被认真回应。</span>
    </footer>
  </div>
</template>

<style scoped>
.error-page {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  overflow: hidden;
  background: #f3f8f5;
}

.error-page__bg {
  position: absolute;
  inset: 0;
  pointer-events: none;
}

.error-page__grid {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(15, 91, 70, 0.045) 1px, transparent 1px),
    linear-gradient(90deg, rgba(15, 91, 70, 0.045) 1px, transparent 1px);
  background-size: 46px 46px;
  mask-image: radial-gradient(80% 70% at 50% 45%, #000 15%, transparent 78%);
}

.error-page__glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(8px);
}

.error-page__glow--one {
  top: -180px;
  right: -120px;
  width: 520px;
  height: 520px;
  background: radial-gradient(circle, rgba(43, 179, 136, 0.22), transparent 68%);
}

.error-page__glow--two {
  bottom: -220px;
  left: -140px;
  width: 560px;
  height: 560px;
  background: radial-gradient(circle, rgba(226, 162, 60, 0.12), transparent 68%);
}

.error-page__top {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 28px 48px;
  z-index: 1;
}

.error-brand {
  display: inline-flex;
  align-items: center;
  gap: 11px;
  color: inherit;
  text-decoration: none;
}

.error-brand__text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.error-brand__text strong {
  color: var(--c-brand-900);
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.01em;
}

.error-brand__text small {
  color: var(--c-text-muted);
  font-size: 11px;
  letter-spacing: 0.14em;
}

.error-page__top-note {
  color: var(--c-text-muted);
  font-size: 12px;
}

.error-page__main {
  position: relative;
  display: flex;
  flex: 1;
  align-items: center;
  justify-content: center;
  gap: clamp(24px, 6vw, 88px);
  width: 100%;
  max-width: 1120px;
  margin: 0 auto;
  padding: 24px 48px 48px;
  z-index: 1;
}

.error-code {
  position: relative;
  flex: none;
  line-height: 0.85;
  user-select: none;
}

.error-code span {
  display: block;
  color: transparent;
  font-family: 'SF Pro Display', 'Helvetica Neue', var(--font-sans);
  font-size: clamp(120px, 17vw, 232px);
  font-weight: 800;
  letter-spacing: -0.06em;
  background: linear-gradient(150deg, #1db486 4%, #0d7657 48%, #0a3e31 100%);
  -webkit-background-clip: text;
  background-clip: text;
  filter: drop-shadow(0 26px 34px rgba(10, 88, 64, 0.18));
}

.error-code i {
  position: absolute;
  right: -12px;
  bottom: 6px;
  width: 54px;
  height: 54px;
  border: 8px solid rgba(43, 179, 136, 0.22);
  border-radius: 50%;
}

.error-copy {
  max-width: 440px;
}

.error-copy__eyebrow {
  color: var(--c-brand-600);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.22em;
}

.error-copy h1 {
  margin: 12px 0 14px;
  color: var(--c-text);
  font-size: clamp(26px, 3vw, 36px);
  font-weight: 700;
  letter-spacing: -0.02em;
  line-height: 1.25;
}

.error-copy__desc {
  margin: 0;
  color: var(--c-text-secondary);
  font-size: 15px;
  line-height: 1.8;
}

.error-copy__hint {
  margin: 12px 0 0;
  padding: 12px 14px;
  border: 1px solid var(--c-border);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.65);
  color: var(--c-text-muted);
  font-size: 13px;
  line-height: 1.7;
}

.error-copy__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 26px;
}

.error-page__foot {
  position: relative;
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 20px 48px 26px;
  color: var(--c-text-muted);
  font-size: 12px;
  z-index: 1;
}

@media (max-width: 880px) {
  .error-page__top {
    padding: 22px 24px;
  }

  .error-page__top-note {
    display: none;
  }

  .error-page__main {
    flex-direction: column;
    gap: 6px;
    align-items: flex-start;
    justify-content: center;
    padding: 20px 24px 40px;
  }

  .error-code span {
    font-size: clamp(100px, 30vw, 160px);
  }

  .error-page__foot {
    flex-direction: column;
    padding: 16px 24px 22px;
  }
}
</style>
