const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');
const nav = require('../../utils/nav');
const ui = require('../../utils/ui');

const PAGE_SIZE = 10;

Page({
  data: {
    filterOptions: [
      { key: 'all', value: 'all', label: '全部' },
      { key: 'unread', value: 'unread', label: '未读' },
    ],
    filter: 'all',
    unreadOnly: false,
    list: [],
    page: 1,
    total: 0,
    hasMore: false,
    loading: true,
    loadingMore: false,
    moreError: false,
    error: false,
    unreadCount: 0,
    readingId: 0,
    markingAll: false,
  },

  onLoad() {
    this._seq = 0;
    this._markingAll = false;
  },

  onShow() {
    if (!auth.ensureLogin()) return;
    this.loadUnread();
    this.reload();
  },

  onPullDownRefresh() {
    const stop = function () {
      wx.stopPullDownRefresh();
    };
    Promise.all([this.loadUnread(), this.reload()]).then(stop, stop);
  },

  onReachBottom() {
    this.loadMore();
  },

  async loadUnread() {
    try {
      const res = await request.get('/notifications/unread-count', null, { silent: true });
      const count = Number(res && res.count) || 0;
      this.setData({ unreadCount: count });
      const app = getApp();
      if (app && app.setUnreadCount) app.setUnreadCount(count);
    } catch (err) {
      // 未读数失败不影响消息列表
    }
  },

  buildParams(page) {
    return { page: page, size: PAGE_SIZE, unreadOnly: this.data.unreadOnly };
  },

  fetchPage(page) {
    return request.get('/notifications', this.buildParams(page), { silent: true });
  },

  async reload() {
    const seq = ++this._seq;
    this.setData({ loading: true, error: false, moreError: false, loadingMore: false });
    try {
      const res = await this.fetchPage(1);
      if (seq !== this._seq) return;
      const list = ((res && res.list) || []).map(format.decorateNotification);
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
      const more = ((res && res.list) || []).map(format.decorateNotification);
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

  onFilterTap(e) {
    const value = e.currentTarget.dataset.value;
    if (!value || value === this.data.filter) return;
    const unreadOnly = value === 'unread';
    this.setData({
      filter: value,
      unreadOnly: unreadOnly,
      list: [],
      page: 1,
      total: 0,
      hasMore: false,
      moreError: false,
    });
    this.reload();
  },

  /** 点击消息：未读先标已读，再按 link 跳转（兼容 tabBar / 普通页面） */
  async onItemTap(e) {
    const index = Number(e.currentTarget.dataset.index);
    const item = this.data.list[index];
    if (!item || this.data.readingId) return;

    let target = item;
    if (!item.isRead) {
      this.setData({ readingId: item.id });
      try {
        await request.post('/notifications/' + item.id + '/read', {}, { silent: true });
        const patch = {};
        patch['list[' + index + '].isRead'] = true;
        this.setData(patch);
        const count = Math.max(0, this.data.unreadCount - 1);
        this.setData({ unreadCount: count });
        const app = getApp();
        if (app && app.setUnreadCount) app.setUnreadCount(count);
        target = Object.assign({}, item, { isRead: true });
      } catch (err) {
        wx.showToast({ title: (err && err.message) || '标记已读失败，请重试', icon: 'none' });
        this.setData({ readingId: 0 });
        return;
      }
      this.setData({ readingId: 0 });
    }

    if (target.link) nav.navigateByLink(target.link);
  },

  async onReadAll() {
    if (this._markingAll || this.data.unreadCount <= 0) return;
    const ok = await ui.confirm({
      title: '全部标为已读',
      content: '将全部未读消息标记为已读？此操作不可撤销。',
      confirmText: '全部已读',
    });
    if (!ok) return;
    this._markingAll = true;
    this.setData({ markingAll: true });
    try {
      await request.post('/notifications/read-all', {}, { silent: true });
      this.setData({ unreadCount: 0 });
      const app = getApp();
      if (app && app.setUnreadCount) app.setUnreadCount(0);
      wx.showToast({ title: '已全部标为已读', icon: 'success', duration: 1200 });
      await this.reload();
      await this.loadUnread();
    } catch (err) {
      wx.showToast({
        title: (err && err.message) || '操作失败，请稍后重试',
        icon: 'none',
        duration: 2400,
      });
    } finally {
      this._markingAll = false;
      this.setData({ markingAll: false });
    }
  },

  onRetry() {
    this.loadUnread();
    this.reload();
  },

  onLoadMoreRetry() {
    this.loadMore();
  },

  onEmptyAction() {
    if (this.data.unreadOnly) {
      this.setData({
        filter: 'all',
        unreadOnly: false,
        list: [],
        page: 1,
        total: 0,
        hasMore: false,
      });
      this.reload();
      return;
    }
    this.onRetry();
  },
});
