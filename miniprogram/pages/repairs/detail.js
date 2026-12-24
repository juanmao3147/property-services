const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');
const ui = require('../../utils/ui');

const POLL_INTERVAL = 10000;
const ESCALATABLE = ['PENDING', 'ASSIGNED', 'PROCESSING', 'REWORK'];

Page({
  data: {
    id: 0,
    repair: null,
    timeline: [],
    loading: true,
    error: false,
    errorMessage: '',
    isOwner: false,
    isStaff: false,
    isAdmin: false,
    barMode: '',
    canEscalate: false,
    active: false,
    statusTip: '',
    acting: false,
    actionName: '',
    modal: '',
    workerName: '',
    completeResult: '',
    completeLen: 0,
    rejectReason: '',
    rejectLen: 0,
    escalateReason: '',
    evaluateScore: 5,
    evaluateScoreLabel: '非常满意',
    evaluateStars: format.starsFor(5),
    evaluateComment: '',
    evaluateLen: 0,
  },

  onLoad(options) {
    this._firstShow = true;
    this._visible = false;
    this._loadingDetail = false;
    this._pendingDetail = null;
    this._pollTimer = null;
    this._id = Number(options && options.id) || 0;
    this.setData({ id: this._id });
    if (!auth.ensureLogin()) return;
    const user = auth.getUser() || {};
    this.setData({
      isOwner: auth.hasRole('OWNER', user),
      isStaff: auth.isStaff(user),
      isAdmin: auth.isAdmin(user),
    });
    if (!this._id) {
      this.setData({ loading: false, error: true, errorMessage: '缺少工单编号，无法查看' });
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
    this._visible = true;
    if (this._firstShow) {
      this._firstShow = false;
      this.syncPolling();
      return;
    }
    if (!this.data.loading) this.loadDetail({ silent: true });
    this.syncPolling();
  },

  onHide() {
    this._visible = false;
    this.stopPolling();
  },

  onUnload() {
    this._visible = false;
    this.stopPolling();
  },

  syncPolling() {
    const shouldPoll = this._visible && this.data.active && !this.data.error;
    if (shouldPoll) {
      if (!this._pollTimer) {
        const self = this;
        this._pollTimer = setInterval(function () {
          if (!self._visible || self.data.acting || self.data.modal || self._loadingDetail) return;
          if (!self.data.active) {
            self.stopPolling();
            return;
          }
          self.loadDetail({ silent: true, poll: true });
        }, POLL_INTERVAL);
      }
    } else {
      this.stopPolling();
    }
  },

  stopPolling() {
    if (this._pollTimer) {
      clearInterval(this._pollTimer);
      this._pollTimer = null;
    }
  },

  async loadDetail(opts) {
    if (!this._id) return;
    if (this._loadingDetail) {
      // 正在刷新时又被调用（如操作成功后刷新）：记录最后一次请求，当前请求结束后补刷
      this._pendingDetail = opts || {};
      return;
    }
    const silent = !!(opts && opts.silent);
    this._loadingDetail = true;
    if (!silent) this.setData({ loading: true, error: false });
    try {
      const res = await request.get('/repairs/' + this._id, null, { silent: true });
      const repair = format.decorateRepair(res);
      const user = auth.getUser() || {};
      const isOwner = auth.hasRole('OWNER', user);
      const isStaff = auth.isStaff(user);
      const isAdmin = auth.isAdmin(user);
      const status = res.status;
      const canEscalate =
        isAdmin && ESCALATABLE.indexOf(status) !== -1 && !res.escalated;
      this.setData({
        repair: repair,
        timeline: repair.timeline,
        loading: false,
        error: false,
        errorMessage: '',
        isOwner: isOwner,
        isStaff: isStaff,
        isAdmin: isAdmin,
        barMode: format.repairBarMode(status, isOwner, isStaff),
        canEscalate: canEscalate,
        active: status !== 'EVALUATED',
        statusTip: format.repairTip(status, isStaff),
      });
      this.syncPolling();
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
      if (this._pendingDetail) {
        const pending = this._pendingDetail;
        this._pendingDetail = null;
        this.loadDetail(pending);
      }
    }
  },

  onRetry() {
    this.loadDetail();
  },

  onBack() {
    const pages = getCurrentPages();
    if (pages.length > 1) wx.navigateBack();
    else wx.switchTab({ url: '/pages/repairs/list' });
  },

  onShareAppMessage() {
    const repair = this.data.repair;
    return {
      title: repair ? '报修工单：' + repair.title : '报修工单详情',
      path: '/pages/repairs/detail?id=' + this._id,
    };
  },

  /* ---------------- 弹层 ---------------- */

  noop() {},

  closeModal() {
    if (this.data.acting) return;
    this.setData({ modal: '' });
  },

  onModalInput(e) {
    const field = e.currentTarget.dataset.field;
    if (!field) return;
    const value = e.detail.value;
    const patch = {};
    patch[field] = value;
    if (field === 'completeResult') patch.completeLen = value.length;
    if (field === 'rejectReason') patch.rejectLen = value.length;
    this.setData(patch);
  },

  onAcceptTap() {
    if (this.data.acting) return;
    const user = auth.getUser() || {};
    const repair = this.data.repair || {};
    this.setData({
      modal: 'accept',
      workerName: repair.workerName || user.realName || '',
    });
  },

  onCompleteTap() {
    if (this.data.acting) return;
    this.setData({ modal: 'complete', completeResult: '', completeLen: 0 });
  },

  onRejectTap() {
    if (this.data.acting) return;
    this.setData({ modal: 'reject', rejectReason: '', rejectLen: 0 });
  },

  onEscalateTap() {
    if (this.data.acting) return;
    this.setData({ modal: 'escalate', escalateReason: '' });
  },

  /* ---------------- 通用操作执行 ---------------- */

  async runAction(name, promise, successText) {
    if (this.data.acting) return;
    this.setData({ acting: true, actionName: name });
    try {
      await promise;
      this.setData({ modal: '' });
      wx.showToast({ title: successText || '操作成功', icon: 'success', duration: 1500 });
      await this.loadDetail({ silent: true });
    } catch (err) {
      wx.showToast({
        title: (err && err.message) || '操作失败，请稍后重试',
        icon: 'none',
        duration: 2600,
      });
      const code = err && err.statusCode;
      if (code === 403 || code === 404 || code === 409) {
        this.setData({ modal: '' });
        await this.loadDetail({ silent: true });
      }
    } finally {
      this.setData({ acting: false, actionName: '' });
    }
  },

  /* ---------------- 工作人员操作 ---------------- */

  onAcceptConfirm() {
    if (this.data.acting) return;
    const workerName = this.data.workerName.trim();
    const payload = workerName ? { workerName: workerName } : {};
    this.runAction(
      'accept',
      request.post('/repairs/' + this._id + '/accept', payload, { silent: true }),
      '已接单派工'
    );
  },

  async onStartTap() {
    if (this.data.acting) return;
    const ok = await ui.confirm({
      title: '开始维修',
      content: '确认已到达现场并开始维修？',
      confirmText: '开始维修',
    });
    if (!ok) return;
    this.runAction(
      'start',
      request.post('/repairs/' + this._id + '/start', {}, { silent: true }),
      '已开始维修'
    );
  },

  onCompleteConfirm() {
    if (this.data.acting) return;
    const repairResult = this.data.completeResult.trim();
    if (repairResult.length < 2) {
      wx.showToast({ title: '请填写维修结果（至少 2 个字）', icon: 'none' });
      return;
    }
    this.runAction(
      'complete',
      request.post(
        '/repairs/' + this._id + '/complete',
        { repairResult: repairResult },
        { silent: true }
      ),
      '维修结果已提交'
    );
  },

  onEscalateConfirm() {
    if (this.data.acting) return;
    const reason = this.data.escalateReason.trim();
    const payload = reason ? { reason: reason } : {};
    this.runAction(
      'escalate',
      request.post('/admin/repairs/' + this._id + '/escalate', payload, { silent: true }),
      '已升级督办'
    );
  },

  /* ---------------- 业主操作 ---------------- */

  async onConfirmTap() {
    if (this.data.acting) return;
    const ok = await ui.confirm({
      title: '确认完成',
      content: '请确认维修结果已达到预期。确认后将进入服务评价环节。',
      confirmText: '确认完成',
    });
    if (!ok) return;
    this.runAction(
      'confirm',
      request.post('/repairs/' + this._id + '/confirm', {}, { silent: true }),
      '已确认完成'
    );
  },

  onRejectConfirm() {
    if (this.data.acting) return;
    const reason = this.data.rejectReason.trim();
    if (reason.length < 2) {
      wx.showToast({ title: '请填写不认可的原因（至少 2 个字）', icon: 'none' });
      return;
    }
    this.runAction(
      'reject',
      request.post('/repairs/' + this._id + '/reject', { reason: reason }, { silent: true }),
      '已申请重办'
    );
  },

  onEvaluateStar(e) {
    const score = Number(e.currentTarget.dataset.score) || 5;
    this.setData({
      evaluateScore: score,
      evaluateStars: format.starsFor(score),
      evaluateScoreLabel: format.scoreLabel(score),
    });
  },

  onEvaluateCommentInput(e) {
    const value = e.detail.value || '';
    this.setData({ evaluateComment: value, evaluateLen: value.length });
  },

  async onEvaluateSubmit() {
    if (this.data.acting) return;
    const score = Number(this.data.evaluateScore) || 0;
    if (score < 1 || score > 5) {
      wx.showToast({ title: '请选择 1–5 星评价', icon: 'none' });
      return;
    }
    const ok = await ui.confirm({
      title: '提交评价',
      content: '提交后将完成本次报修闭环，确认提交 ' + score + ' 星评价？',
      confirmText: '提交评价',
    });
    if (!ok) return;
    const comment = this.data.evaluateComment.trim();
    const payload = { score: score };
    if (comment) payload.comment = comment;
    this.runAction(
      'evaluate',
      request.post('/repairs/' + this._id + '/evaluate', payload, { silent: true }),
      '评价提交成功'
    );
  },

  onCall() {
    const repair = this.data.repair || {};
    const phone = repair.contactPhone || repair.ownerPhone || '';
    if (!phone) return;
    wx.makePhoneCall({ phoneNumber: phone, fail: function () {} });
  },

  onPreviewImage(e) {
    const group = e.currentTarget.dataset.group;
    const src = e.currentTarget.dataset.src;
    const repair = this.data.repair || {};
    const urls = group === 'complete' ? repair.completeImages || [] : repair.images || [];
    if (!urls.length && !src) return;
    wx.previewImage({ current: src || urls[0], urls: urls.length ? urls : [src] });
  },
});
