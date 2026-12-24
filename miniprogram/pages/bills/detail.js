const config = require('../../config/index');
const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');
const subscribe = require('../../utils/subscribe');

Page({
  data: {
    id: 0,
    bill: null,
    loading: true,
    error: false,
    errorMessage: '',
    isStaff: false,
    isOwner: false,
    statusTip: '',
    payModal: false,
    payMethods: config.payMethods,
    payMethod: 'WECHAT',
    payMethodLabel: '微信支付',
    payRemark: '',
    paying: false,
  },

  onLoad(options) {
    this._firstShow = true;
    this._loadingDetail = false;
    this._id = Number(options && options.id) || 0;
    this.setData({ id: this._id });
    if (!auth.ensureLogin()) return;
    const user = auth.getUser() || {};
    this.setData({
      isStaff: auth.isStaff(user),
      isOwner: auth.hasRole('OWNER', user),
    });
    if (!this._id) {
      this.setData({ loading: false, error: true, errorMessage: '缺少账单编号，无法查看' });
      return;
    }
    this.loadDetail();
  },

  onShow() {
    if (!this._id) return;
    if (!auth.getToken()) {
      auth.ensureLogin();
      return;
    }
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
      const res = await request.get('/bills/' + this._id, null, { silent: true });
      const bill = format.decorateBill(res);
      const isStaff = auth.isStaff();
      const isOwner = auth.hasRole('OWNER');
      this.setData({
        bill: bill,
        loading: false,
        error: false,
        errorMessage: '',
        isStaff: isStaff,
        isOwner: isOwner,
        statusTip: format.billTip(res.status, isStaff),
      });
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
    if (pages.length > 1) wx.navigateBack();
    else wx.switchTab({ url: '/pages/bills/list' });
  },

  /* ---------------- 缴费弹层 ---------------- */

  noop() {},

  onPayTap() {
    const bill = this.data.bill;
    if (this.data.paying || !bill || !bill.canPay) return;
    this.setData({
      payModal: true,
      payMethod: 'WECHAT',
      payMethodLabel: '微信支付',
      payRemark: '',
    });
  },

  closePayModal() {
    if (this.data.paying) return;
    this.setData({ payModal: false });
  },

  onPayMethodSelect(e) {
    if (this.data.paying) return;
    const value = e.currentTarget.dataset.value;
    const method = config.payMethods.filter(function (m) {
      return m.value === value;
    })[0];
    if (!method) return;
    this.setData({ payMethod: method.value, payMethodLabel: method.label });
  },

  onRemarkInput(e) {
    this.setData({ payRemark: e.detail.value || '' });
  },

  async onPayConfirm() {
    if (this.data.paying || !this.data.bill) return;
    const remark = this.data.payRemark.trim();
    this.setData({ paying: true });
    subscribe.requestSubscribe().catch(function () {});
    try {
      const payload = { payMethod: this.data.payMethod };
      if (remark) payload.remark = remark;
      await request.post('/bills/' + this._id + '/pay', payload, { silent: true });
      this.setData({ payModal: false });
      wx.showToast({
        title: this.data.isStaff ? '缴费登记成功' : '缴费成功',
        icon: 'success',
        duration: 1500,
      });
      await this.loadDetail({ silent: true });
    } catch (err) {
      wx.showToast({
        title: (err && err.message) || '缴费失败，请稍后重试',
        icon: 'none',
        duration: 2600,
      });
      if (err && (err.statusCode === 404 || err.statusCode === 409)) {
        this.setData({ payModal: false });
        await this.loadDetail({ silent: true });
      }
    } finally {
      this.setData({ paying: false });
    }
  },
});
