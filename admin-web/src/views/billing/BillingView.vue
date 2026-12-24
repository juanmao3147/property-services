<script setup lang="ts">
import { onMounted, ref } from 'vue'
import PageHeader from '@/components/PageHeader.vue'
import BillListTab from './components/BillListTab.vue'
import PaymentListTab from './components/PaymentListTab.vue'
import FeeStandardTab from './components/FeeStandardTab.vue'
import ParkingSpaceTab from './components/ParkingSpaceTab.vue'
import { communityApi } from '@/api/community'
import type { CommunityOption } from '@/types/community'

const activeTab = ref('bills')
const communityOptions = ref<CommunityOption[]>([])

async function loadCommunities(): Promise<void> {
  try {
    const list = await communityApi.list({ silent: true })
    communityOptions.value = (list ?? []).map((item) => ({ id: item.id, name: item.name }))
  } catch {
    // 小区下拉静默降级，不影响各 Tab 主流程
  }
}

onMounted(() => {
  void loadCommunities()
})
</script>

<template>
  <div class="billing-page">
    <PageHeader
      eyebrow="物业业务"
      title="费用管理"
      description="管理收费标准、停车位、月度账单生成、缴费登记与缴费记录，账单生成与逾期标记均幂等可重试。"
    />

    <el-tabs v-model="activeTab" class="billing-tabs">
      <el-tab-pane label="账单列表" name="bills">
        <BillListTab v-if="activeTab === 'bills'" :community-options="communityOptions" />
      </el-tab-pane>
      <el-tab-pane label="缴费记录" name="payments">
        <PaymentListTab v-if="activeTab === 'payments'" :community-options="communityOptions" />
      </el-tab-pane>
      <el-tab-pane label="收费标准" name="standards">
        <FeeStandardTab v-if="activeTab === 'standards'" :community-options="communityOptions" />
      </el-tab-pane>
      <el-tab-pane label="停车位" name="parking">
        <ParkingSpaceTab v-if="activeTab === 'parking'" :community-options="communityOptions" />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style>
/* --------------------------------------------------------------------------
   费用管理各 Tab 共用样式（仅用于本页面，类名统一 billing- 前缀）
   -------------------------------------------------------------------------- */
.billing-page {
  min-width: 0;
}

.billing-tabs .el-tabs__header {
  margin-bottom: 14px;
  padding: 4px 16px 0;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.billing-tabs .el-tabs__nav-wrap::after {
  height: 0;
}

.billing-tabs .el-tabs__item {
  height: 46px;
  font-size: 13.5px;
  font-weight: 550;
}

.billing-tabs .el-tabs__content {
  overflow: visible;
}

.billing-tab {
  min-width: 0;
}

.billing-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  margin-bottom: 12px;
}

.billing-toolbar__title {
  margin: 0;
  color: var(--c-text);
  font-size: 15px;
  font-weight: 650;
}

.billing-toolbar__sub {
  margin: 4px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.6;
}

.billing-toolbar__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.billing-filter-card {
  padding: 14px 16px;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.billing-filter-grid {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px 14px;
}

.billing-field {
  display: flex;
  flex: 1 1 148px;
  flex-direction: column;
  gap: 6px;
  min-width: 138px;
  max-width: 200px;
}

.billing-field--wide {
  flex: 1.7 1 230px;
  max-width: 310px;
}

.billing-field__label {
  color: var(--c-text-secondary);
  font-size: 12px;
  font-weight: 600;
}

.billing-field .el-select,
.billing-field .el-input,
.billing-field .el-date-editor {
  width: 100%;
}

.billing-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.billing-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}

.billing-stat {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 5px 12px;
  border: 1px solid var(--c-border-light);
  border-radius: var(--radius-pill);
  background: var(--c-surface-soft);
  color: var(--c-text-secondary);
  font-size: 12px;
}

.billing-stat b {
  color: var(--c-text);
  font-size: 14px;
  font-variant-numeric: tabular-nums;
}

.billing-stat--warn b {
  color: var(--c-warning);
}

.billing-stat--danger b {
  color: var(--c-danger);
}

.billing-stat--ok b {
  color: var(--c-success);
}

.billing-alert {
  margin-top: 12px;
  border-radius: var(--radius-md);
}

.billing-table-card {
  margin-top: 14px;
  overflow: hidden;
  border: 1px solid var(--c-border);
  border-radius: var(--radius-lg);
  background: var(--c-surface);
  box-shadow: var(--shadow-card);
}

.billing-table-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 6px 16px;
  padding: 15px 18px 11px;
}

.billing-table-title {
  margin: 0;
  color: var(--c-text);
  font-size: 15px;
  font-weight: 650;
}

.billing-table-sub {
  margin: 5px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.6;
}

.billing-table-meta {
  color: var(--c-text-muted);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.billing-inline-alert {
  width: calc(100% - 32px);
  margin: 0 16px 12px;
}

.billing-table {
  width: 100%;
}

.billing-order-link {
  padding: 0;
  font-family: var(--font-mono);
  font-size: 12.5px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.billing-cell-main {
  color: var(--c-text);
  font-size: 13px;
  line-height: 1.45;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.billing-cell-strong {
  color: var(--c-text);
  font-weight: 550;
}

.billing-cell-sub {
  margin-top: 3px;
  color: var(--c-text-muted);
  font-size: 11.5px;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.billing-cell-muted {
  color: var(--c-text-muted);
  font-size: 12px;
}

.billing-amount {
  color: var(--c-text);
  font-weight: 650;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.billing-tag-stack {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.billing-row-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0 4px;
}

.billing-row-actions .el-button {
  margin-left: 0;
  padding: 4px 2px;
  font-size: 12px;
}

.billing-pager {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 14px;
  padding: 12px 18px 16px;
}

.billing-pager__total {
  margin-right: auto;
  color: var(--c-text-muted);
  font-size: 12px;
}

/* 详情抽屉 */
.billing-drawer {
  max-width: 94vw;
}

.billing-drawer-head {
  min-width: 0;
  padding-right: 8px;
}

.billing-drawer-eyebrow {
  margin: 0 0 4px;
  color: var(--c-brand-600);
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.billing-drawer-title {
  margin: 0;
  color: var(--c-text);
  font-size: 19px;
  font-weight: 700;
  line-height: 1.35;
  word-break: break-word;
}

.billing-drawer-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 9px;
}

.billing-drawer-body {
  min-height: 200px;
  padding: 2px 4px 12px;
}

.billing-detail-alert {
  margin-bottom: 14px;
  border-radius: var(--radius-md);
}

.billing-detail-section {
  margin-bottom: 22px;
}

.billing-detail-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 10px;
  color: var(--c-text);
  font-size: 13px;
  font-weight: 650;
}

.billing-detail-title::before {
  width: 3px;
  height: 14px;
  border-radius: 2px;
  background: var(--c-brand-400);
  content: '';
}

.billing-detail-text {
  margin: 0;
  color: var(--c-text-secondary);
  font-size: 13px;
  line-height: 1.75;
  white-space: pre-wrap;
  word-break: break-word;
}

.billing-desc-sub {
  margin-left: 4px;
  color: var(--c-text-muted);
  font-size: 12px;
}

.billing-detail-empty {
  padding: 40px 0;
}

.billing-drawer-footer {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

.billing-payment-box {
  padding: 12px 14px;
  border: 1px solid var(--c-brand-100);
  border-radius: var(--radius-md);
  background: var(--c-brand-50);
}

.billing-empty-box {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  padding: 12px 14px;
  border: 1px dashed var(--c-border-strong);
  border-radius: var(--radius-md);
  background: var(--c-surface-soft);
  color: var(--c-text-secondary);
  font-size: 12.5px;
}

.billing-dialog-error {
  margin-bottom: 12px;
  border-radius: var(--radius-sm);
}

.billing-dialog-summary {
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

.billing-dialog-summary b {
  color: var(--c-text);
  font-weight: 600;
}

.billing-form-hint {
  margin: 2px 0 0;
  color: var(--c-text-muted);
  font-size: 12px;
  line-height: 1.7;
}

.billing-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 14px;
}

.billing-form-grid .billing-span-2 {
  grid-column: span 2;
}

@media (max-width: 600px) {
  .billing-form-grid {
    grid-template-columns: 1fr;
  }

  .billing-form-grid .billing-span-2 {
    grid-column: span 1;
  }
}
</style>
