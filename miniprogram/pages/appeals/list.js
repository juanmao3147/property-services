const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');
const nav = require('../../utils/nav');

const PAGE_SIZE = 10;

Page({
  data: {
    isOwner: false,
    isStaff: false,
    typeOptions: [
      { key: 'all', value: '', label: '全部类型' },
      { key: 'APPEAL', value: 'APPEAL', label: '便民诉求' },
      { key: 'COMPLAINT', value: 'COMPLAINT', label: '投诉' },
    ],
    statusOptions: [
      { key: 'all', value: '', label: '全部状态' },
      { key: 'PENDING', value: 'PENDING', label: '待受理' },
      { key: 'ACCEPTED', value: 'ACCEPTED', label: '已受理' },
      { key: 'PROCESSING', value: 'PROCESSING', label: '处理中' },
      { key: 'REPLIED', value: 'REPLIED', label: '待确认办结' },
      { key: 'COMPLETED', value: 'COMPLETED', label: '已办结' },
    ],
    type: '',
    status: '',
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
    const intent = nav.takeIntent('appeals');
    const nextType = intent && intent.type !== undefined ? intent.type : this.data.type;
    const nextStatus = intent && intent.status !== undefined ? intent.status : this.data.status;
    const filtersChanged = nextType !== this.data.type || nextStatus !== this.data.status;

    this.setData({
      isOwner: isOwner,
      isStaff: isStaff,
      type: nextType,
      status: nextStatus,
      filtered: !!nextType || !!nextStatus,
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
    if (this.data.type) params.type = this.data.type;
    if (this.data.status) params.status = this.data.status;
    return params;
  },

  fetchPage(page) {
    return request.get('/appeals', this.buildParams(page), { silent: true });
  },

  async reload() {
    const seq = ++this._seq;
    this.setData({ loading: true, error: false, moreError: false, loadingMore: false });
    try {
      const res = await this.fetchPage(1);
      if (seq !== this._seq) return;
      const list = ((res && res.list) || []).map(format.decorateAppeal);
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
      const more = ((res && res.list) || []).map(format.decorateAppeal);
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

  onTypeTap(e) {
    const value = e.currentTarget.dataset.value;
    if (value === this.data.type) return;
    this.applyFilters({ type: value, filtered: !!value || !!this.data.status });
  },

  onStatusTap(e) {
    const value = e.currentTarget.dataset.value;
    if (value === this.data.status) return;
    this.applyFilters({ status: value, filtered: !!value || !!this.data.type });
  },

  resetFilters() {
    this.applyFilters({ type: '', status: '', filtered: false });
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
      wx.navigateTo({ url: '/pages/appeals/create' });
      return;
    }
    this.reload();
  },
});
