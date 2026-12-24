const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');

Page({
  data: {
    id: 0,
    announcement: null,
    loading: true,
    error: false,
    errorMessage: '',
    isStaff: false,
  },

  onLoad(options) {
    this._firstShow = true;
    this._loadingDetail = false;
    this._id = Number(options && options.id) || 0;
    this.setData({ id: this._id, isStaff: auth.isStaff() });
    if (!this._id) {
      this.setData({ loading: false, error: true, errorMessage: '缺少公告编号，无法查看' });
      return;
    }
    if (!auth.ensureLogin()) return;
    this.loadDetail();
  },

  onShow() {
    if (!auth.getToken() || !this._id) return;
    if (this._firstShow) {
      this._firstShow = false;
      return;
    }
    if (!this.data.loading) this.loadDetail({ silent: true });
  },

  async loadDetail(opts) {
    if (this._loadingDetail) return;
    const silent = !!(opts && opts.silent);
    this._loadingDetail = true;
    if (!silent) this.setData({ loading: true, error: false });
    try {
      const res = await request.get('/announcements/' + this._id, null, { silent: true });
      const announcement = format.decorateAnnouncement(res);
      this.setData({ announcement: announcement, loading: false, error: false, errorMessage: '' });
    } catch (err) {
      if (!silent) {
        this.setData({
          loading: false,
          error: true,
          errorMessage: (err && err.message) || '加载失败，请稍后重试',
        });
      }
    } finally {
      this._loadingDetail = false;
    }
  },

  onRetry() {
    this.loadDetail();
  },

  onBack() {
    const pages = getCurrentPages();
    if (pages.length > 1) {
      wx.navigateBack();
    } else {
      wx.redirectTo({ url: '/pages/announcements/list' });
    }
  },

  onShareAppMessage() {
    const item = this.data.announcement;
    return {
      title: item ? item.title : '小区公告',
      path: '/pages/announcements/detail?id=' + this._id,
    };
  },
});
