const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');

const PAGE_SIZE = 10;

Page({
  data: {
    isStaff: false,
    categories: [
      { key: 'all', value: '', label: '全部' },
      { key: 'NOTICE', value: 'NOTICE', label: '小区公告' },
      { key: 'RENOVATION', value: 'RENOVATION', label: '装修通知' },
    ],
    category: '',
    statusOptions: [
      { key: 'all', value: '', label: '全部状态' },
      { key: 'PUBLISHED', value: 'PUBLISHED', label: '已发布' },
      { key: 'DRAFT', value: 'DRAFT', label: '草稿' },
    ],
    status: '',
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
    this.setData({ isStaff: auth.isStaff() });
  },

  onShow() {
    if (!auth.ensureLogin()) return;
    // 角色 / 登录态可能变化，进入页面时同步一次
    const isStaff = auth.isStaff();
    if (isStaff !== this.data.isStaff) this.setData({ isStaff: isStaff });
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
    if (this.data.category) params.category = this.data.category;
    if (this.data.isStaff && this.data.status) params.status = this.data.status;
    return params;
  },

  fetchPage(page) {
    return request.get('/announcements', this.buildParams(page), { silent: true });
  },

  async reload() {
    const seq = ++this._seq;
    this.setData({ loading: true, error: false, moreError: false, loadingMore: false });
    try {
      const res = await this.fetchPage(1);
      if (seq !== this._seq) return;
      const list = ((res && res.list) || []).map(format.decorateAnnouncement);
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
      const more = ((res && res.list) || []).map(format.decorateAnnouncement);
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

  onCategoryTap(e) {
    const value = e.currentTarget.dataset.value;
    if (value === this.data.category) return;
    this.setData({ category: value, list: [], page: 1, total: 0, hasMore: false });
    this.reload();
  },

  onStatusTap(e) {
    const value = e.currentTarget.dataset.value;
    if (value === this.data.status) return;
    this.setData({ status: value, list: [], page: 1, total: 0, hasMore: false });
    this.reload();
  },

  onRetry() {
    this.reload();
  },

  onLoadMoreRetry() {
    this.loadMore();
  },
});
