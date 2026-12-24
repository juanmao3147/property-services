const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');
const nav = require('../../utils/nav');

const PAGE_SIZE = 10;

Page({
  data: {
    isOwner: false,
    isStaff: false,
    statusOptions: [
      { key: 'all', value: '', label: '全部' },
      { key: 'PENDING', value: 'PENDING', label: '待受理' },
      { key: 'ASSIGNED', value: 'ASSIGNED', label: '已派工' },
      { key: 'PROCESSING', value: 'PROCESSING', label: '维修中' },
      { key: 'PENDING_CONFIRM', value: 'PENDING_CONFIRM', label: '待确认' },
      { key: 'REWORK', value: 'REWORK', label: '返工中' },
      { key: 'CONFIRMED', value: 'CONFIRMED', label: '已确认' },
      { key: 'EVALUATED', value: 'EVALUATED', label: '已评价' },
    ],
    status: '',
    overdueOnly: false,
    filtered: false,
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
    const user = auth.getUser();
    this.setData({
      isOwner: auth.hasRole('OWNER', user),
      isStaff: auth.isStaff(user),
    });
  },

  onShow() {
    if (!auth.ensureLogin()) return;
    const user = auth.getUser();
    const isOwner = auth.hasRole('OWNER', user);
    const isStaff = auth.isStaff(user);
    const intent = nav.takeIntent('repairs');
    const nextStatus = intent && intent.status !== undefined ? intent.status : this.data.status;
    const nextOverdue = intent && intent.overdueOnly !== undefined ? !!intent.overdueOnly : this.data.overdueOnly;
    const filtersChanged = nextStatus !== this.data.status || nextOverdue !== this.data.overdueOnly;

    this.setData({
      isOwner: isOwner,
      isStaff: isStaff,
      status: nextStatus,
      overdueOnly: nextOverdue,
      filtered: !!nextStatus || nextOverdue,
    });
    if (filtersChanged) {
      this.setData({ list: [], page: 1, total: 0, hasMore: false, moreError: false });
    }
    this.reload();
  },

  onPullDownRefresh() {
    this.reload().then(
      function () {
        wx.stopPullDownRefresh();
      },
      function () {
        wx.stopPullDownRefresh();
      }
    );
  },

  onReachBottom() {
    this.loadMore();
  },

  buildParams(page) {
    const params = { page: page, size: PAGE_SIZE };
    if (this.data.status) params.status = this.data.status;
    if (this.data.overdueOnly) params.overdueOnly = true;
    return params;
  },

  fetchPage(page) {
    return request.get('/repairs', this.buildParams(page), { silent: true });
  },

  async reload() {
    const seq = ++this._seq;
    this.setData({ loading: true, error: false, moreError: false, loadingMore: false });
    try {
      const res = await this.fetchPage(1);
      if (seq !== this._seq) return;
      const list = ((res && res.list) || []).map(format.decorateRepair);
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
      const more = ((res && res.list) || []).map(format.decorateRepair);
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
    if (value === this.data.status && !this.data.overdueOnly) return;
    this.applyFilters({ status: value, overdueOnly: false, filtered: !!value });
  },

  onOverdueToggle() {
    const next = !this.data.overdueOnly;
    this.applyFilters({ overdueOnly: next, status: next ? '' : this.data.status, filtered: next });
  },

  resetFilters() {
    this.applyFilters({ status: '', overdueOnly: false, filtered: false });
  },

  onRetry() {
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
    if (this.data.isOwner) {
      wx.navigateTo({ url: '/pages/repairs/create' });
      return;
    }
    this.reload();
  },

  goCreate() {
    wx.navigateTo({ url: '/pages/repairs/create' });
  },
});
