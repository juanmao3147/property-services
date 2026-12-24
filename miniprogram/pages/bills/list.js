const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');

const PAGE_SIZE = 10;

function pad2(n) {
  return n < 10 ? '0' + n : String(n);
}

/** 账期下拉：全部账期 + 最近 12 个月（本月 / 上月 / 更早） */
function buildPeriodOptions() {
  const options = [{ key: 'all', value: '', label: '全部账期' }];
  const now = new Date();
  for (let i = 0; i < 12; i += 1) {
    const d = new Date(now.getFullYear(), now.getMonth() - i, 1);
    const value = d.getFullYear() + '-' + pad2(d.getMonth() + 1);
    let suffix = '';
    if (i === 0) suffix = '（本月）';
    else if (i === 1) suffix = '（上月）';
    options.push({ key: value, value: value, label: value + suffix });
  }
  return options;
}

function emptySummary() {
  return {
    pendingAmountText: '0.00',
    pendingCount: 0,
    overdueAmountText: '0.00',
    overdueCount: 0,
    paidCount: 0,
  };
}

Page({
  data: {
    isStaff: false,
    statusOptions: [
      { key: 'all', value: '', label: '全部' },
      { key: 'UNPAID', value: 'UNPAID', label: '待缴费' },
      { key: 'OVERDUE', value: 'OVERDUE', label: '已逾期' },
      { key: 'PAID', value: 'PAID', label: '已缴清' },
    ],
    status: '',
    feeTypeOptions: [
      { key: 'all', value: '', label: '全部类型' },
      { key: 'PROPERTY', value: 'PROPERTY', label: '物业费' },
      { key: 'PARKING', value: 'PARKING', label: '停车费' },
    ],
    feeType: '',
    periodOptions: [],
    periodIndex: 0,
    period: '',
    filtered: false,
    summary: emptySummary(),
    summaryLoaded: false,
    list: [],
    page: 1,
    total: 0,
    hasMore: false,
    loading: true,
    loadingMore: false,
    moreError: false,
    error: false,
  },

  onLoad() {
    this._seq = 0;
    this._summaryLoading = false;
    this.setData({
      isStaff: auth.isStaff(),
      periodOptions: buildPeriodOptions(),
    });
  },

  onShow() {
    if (!auth.ensureLogin()) return;
    this.setData({ isStaff: auth.isStaff() });
    this.loadSummary();
    this.reload();
  },

  onPullDownRefresh() {
    const stop = function () {
      wx.stopPullDownRefresh();
    };
    Promise.all([this.reload(), this.loadSummary()]).then(stop, stop);
  },

  onReachBottom() {
    this.loadMore();
  },

  /** 费用汇总：不随当前筛选变化，始终统计当前角色可见的全部账单（最近 100 条） */
  async loadSummary() {
    if (this._summaryLoading) return;
    this._summaryLoading = true;
    try {
      const res = await request.get('/bills', { page: 1, size: 100 }, { silent: true });
      const list = (res && res.list) || [];
      const pending = list.filter(function (b) {
        return b.status === 'UNPAID' || b.status === 'OVERDUE';
      });
      const overdue = list.filter(function (b) {
        return b.status === 'OVERDUE';
      });
      const paid = list.filter(function (b) {
        return b.status === 'PAID';
      });
      this.setData({
        summaryLoaded: true,
        summary: {
          pendingAmountText: format.money(format.sumAmount(pending, 'amount')),
          pendingCount: pending.length,
          overdueAmountText: format.money(format.sumAmount(overdue, 'amount')),
          overdueCount: overdue.length,
          paidCount: paid.length,
        },
      });
    } catch (err) {
      // 汇总失败不阻塞列表；用户可下拉刷新重试
    } finally {
      this._summaryLoading = false;
    }
  },

  buildParams(page) {
    const params = { page: page, size: PAGE_SIZE };
    if (this.data.status) params.status = this.data.status;
    if (this.data.feeType) params.feeType = this.data.feeType;
    if (this.data.period) params.period = this.data.period;
    return params;
  },

  fetchPage(page) {
    return request.get('/bills', this.buildParams(page), { silent: true });
  },

  async reload() {
    const seq = ++this._seq;
    this.setData({ loading: true, error: false, moreError: false, loadingMore: false });
    try {
      const res = await this.fetchPage(1);
      if (seq !== this._seq) return;
      const list = ((res && res.list) || []).map(format.decorateBill);
      this.setData({
        list: list,
        page: 1,
        total: (res && res.total) || list.length,
        hasMore: format.hasMore(res, 1, PAGE_SIZE),
        loading: false,
        error: false,
      });
    } catch (err) {
      if (seq !== this._seq) return;
      const hasList = this.data.list.length > 0;
      this.setData({ loading: false, error: !hasList });
      if (hasList) {
        wx.showToast({ title: (err && err.message) || '加载失败，请重试', icon: 'none' });
      }
    }
  },

  async loadMore() {
    if (this.data.loading || this.data.loadingMore || !this.data.hasMore) return;
    const seq = this._seq;
    const next = this.data.page + 1;
    this.setData({ loadingMore: true, moreError: false });
    try {
      const res = await this.fetchPage(next);
      if (seq !== this._seq) return;
      const more = ((res && res.list) || []).map(format.decorateBill);
      this.setData({
        list: this.data.list.concat(more),
        page: next,
        total: (res && res.total) || this.data.total,
        hasMore: format.hasMore(res, next, PAGE_SIZE),
        loadingMore: false,
      });
    } catch (err) {
      if (seq !== this._seq) return;
      this.setData({ loadingMore: false, moreError: true });
    }
  },

  applyFilters(patch) {
    this.setData(
      Object.assign({ list: [], page: 1, total: 0, hasMore: false, moreError: false }, patch)
    );
    this.reload();
  },

  onStatusTap(e) {
    const value = e.currentTarget.dataset.value;
    if (value === this.data.status) return;
    this.applyFilters({
      status: value,
      filtered: !!value || !!this.data.feeType || !!this.data.period,
    });
  },

  onFeeTypeTap(e) {
    const value = e.currentTarget.dataset.value;
    if (value === this.data.feeType) return;
    this.applyFilters({
      feeType: value,
      filtered: !!value || !!this.data.status || !!this.data.period,
    });
  },

  onPeriodChange(e) {
    const index = Number(e.detail.value) || 0;
    const option = this.data.periodOptions[index] || { value: '' };
    if (option.value === this.data.period) return;
    this.applyFilters({
      periodIndex: index,
      period: option.value,
      filtered: !!option.value || !!this.data.status || !!this.data.feeType,
    });
  },

  resetFilters() {
    this.applyFilters({ status: '', feeType: '', period: '', periodIndex: 0, filtered: false });
  },

  onRetry() {
    this.loadSummary();
    this.reload();
  },

  onLoadMoreRetry() {
    this.loadMore();
  },

  onEmptyAction() {
    if (this.data.filtered) {
      this.resetFilters();
      return;
    }
    this.onRetry();
  },
});
