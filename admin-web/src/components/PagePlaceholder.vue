<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, Check, Location, SetUp } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'

/**
 * 占位页统一骨架：由 admin-core 预置，后续页面代理直接替换对应的 view 文件即可
 *（无需修改路由、菜单与鉴权配置）。
 */
withDefaults(
  defineProps<{
    eyebrow?: string
    title: string
    description: string
    /** 后续 PR 计划交付的能力，给评审与接续开发一个清晰范围 */
    features?: string[]
  }>(),
  { features: () => [] },
)

const route = useRoute()
const router = useRouter()

function goDashboard(): void {
  void router.push('/dashboard')
}
</script>

<template>
  <div class="placeholder-page">
    <PageHeader :eyebrow="eyebrow" :title="title" :description="description" />

    <section class="placeholder-panel">
      <div class="placeholder-panel__decor" aria-hidden="true"></div>

      <div class="placeholder-panel__visual" aria-hidden="true">
        <span class="placeholder-visual__orbit placeholder-visual__orbit--outer"></span>
        <span class="placeholder-visual__orbit placeholder-visual__orbit--inner"></span>
        <span class="placeholder-visual__icon">
          <el-icon><SetUp /></el-icon>
        </span>
        <span class="placeholder-visual__chip">COMING SOON</span>
      </div>

      <div class="placeholder-panel__body">
        <span class="placeholder-badge">
          <i aria-hidden="true"></i>
          占位页面 · 功能页面由后续 PR 交付
        </span>
        <h2>页面骨架与访问权限已就绪</h2>
        <p class="placeholder-panel__desc">
          当前页面的路由、侧栏菜单与角色鉴权已配置完成。本文件为
          <code>admin-core</code> 预置占位页，后续业务 PR 将直接替换该视图，实现完整的数据列表、筛选与操作交互。
        </p>

        <ul v-if="features.length" class="placeholder-features">
          <li v-for="feature in features" :key="feature">
            <span class="placeholder-features__check"><el-icon><Check /></el-icon></span>
            <span>{{ feature }}</span>
          </li>
        </ul>

        <div class="placeholder-panel__foot">
          <span class="placeholder-route">
            <el-icon><Location /></el-icon>
            当前路由 <code>{{ route.path }}</code>
          </span>
          <el-button type="primary" plain @click="goDashboard">
            返回数据看板
            <el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.placeholder-panel {
  position: relative;
  display: flex;
  gap: 44px;
  align-items: center;
  overflow: hidden;
  padding: 46px 48px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-xl);
  background:
    radial-gradient(460px 260px at 0% 0%, rgba(43, 179, 136, 0.1), transparent 72%),
    var(--c-surface);
  box-shadow: var(--shadow-card);
}

.placeholder-panel::before {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(15, 91, 70, 0.035) 1px, transparent 1px),
    linear-gradient(90deg, rgba(15, 91, 70, 0.035) 1px, transparent 1px);
  background-size: 34px 34px;
  mask-image: linear-gradient(90deg, rgba(0, 0, 0, 0.7), transparent 72%);
  content: '';
  pointer-events: none;
}

.placeholder-panel__decor {
  position: absolute;
  top: -70px;
  right: -40px;
  width: 240px;
  height: 240px;
  border: 1px dashed rgba(15, 145, 103, 0.18);
  border-radius: 50%;
  pointer-events: none;
}

.placeholder-panel__visual {
  position: relative;
  display: flex;
  flex: none;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 210px;
  height: 210px;
  z-index: 1;
}

.placeholder-visual__orbit {
  position: absolute;
  border-radius: 50%;
}

.placeholder-visual__orbit--outer {
  inset: 0;
  border: 1px dashed rgba(15, 145, 103, 0.26);
  animation: placeholder-spin 26s linear infinite;
}

.placeholder-visual__orbit--inner {
  inset: 26px;
  border: 1px solid rgba(15, 145, 103, 0.12);
  background: radial-gradient(circle at 40% 32%, rgba(214, 247, 233, 0.95), rgba(238, 250, 245, 0.55));
}

.placeholder-visual__icon {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 92px;
  height: 92px;
  border: 1px solid rgba(15, 145, 103, 0.18);
  border-radius: 28px;
  background: linear-gradient(145deg, #ffffff, #e7f9f1);
  color: var(--c-brand-600);
  font-size: 40px;
  box-shadow: 0 18px 34px -18px rgba(10, 93, 68, 0.45);
}

.placeholder-visual__chip {
  position: relative;
  margin-top: 12px;
  padding: 3px 10px;
  border: 1px solid rgba(15, 145, 103, 0.18);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.85);
  color: var(--c-brand-600);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.16em;
}

.placeholder-panel__body {
  position: relative;
  min-width: 0;
  z-index: 1;
}

.placeholder-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border: 1px solid rgba(226, 162, 60, 0.26);
  border-radius: 999px;
  background: #fff9ee;
  color: #9a6a16;
  font-size: 12px;
  font-weight: 600;
}

.placeholder-badge i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #e2a23c;
  box-shadow: 0 0 0 3px rgba(226, 162, 60, 0.18);
}

.placeholder-panel__body h2 {
  margin: 18px 0 10px;
  color: var(--c-text);
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.01em;
}

.placeholder-panel__desc {
  max-width: 640px;
  margin: 0;
  color: var(--c-text-secondary);
  font-size: 14px;
  line-height: 1.8;
}

.placeholder-panel__desc code,
.placeholder-route code {
  padding: 2px 7px;
  border-radius: 6px;
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-family: var(--font-mono);
  font-size: 12px;
}

.placeholder-features {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 24px;
  margin: 22px 0 0;
  padding: 0;
  list-style: none;
}

.placeholder-features li {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  color: var(--c-text-secondary);
  font-size: 13px;
  line-height: 1.55;
}

.placeholder-features__check {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  margin-top: 1px;
  border-radius: 50%;
  background: var(--c-brand-50);
  color: var(--c-brand-600);
  font-size: 11px;
}

.placeholder-panel__foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 28px;
  padding-top: 20px;
  border-top: 1px dashed var(--c-border);
}

.placeholder-route {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--c-text-muted);
  font-size: 12px;
}

@keyframes placeholder-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 900px) {
  .placeholder-panel {
    flex-direction: column;
    align-items: flex-start;
    gap: 20px;
    padding: 30px 26px;
  }

  .placeholder-panel__visual {
    width: 150px;
    height: 150px;
  }

  .placeholder-visual__icon {
    width: 68px;
    height: 68px;
    border-radius: 22px;
    font-size: 30px;
  }
}

@media (max-width: 640px) {
  .placeholder-features {
    grid-template-columns: 1fr;
  }
}
</style>
