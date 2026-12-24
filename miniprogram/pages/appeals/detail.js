const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');
const ui = require('../../utils/ui');

const POLL_INTERVAL = 10000;

const STAFF_ACTIONS = {
  PENDING: { action: 'accept', label: '受理诉求' },
  ACCEPTED: { action: 'process', label: '开始处理' },
  PROCESSING: { action: 'reply', label: '反馈处理结果' },
  REPLIED: { action: 'complete', label: '确认办结' },
};

Page({
  data: {
    id: 0,
    appeal: null,
    timeline: [],
    supervisions: [],
    loading: true,
    error: false,
    errorMessage: '',
    isOwner: false,
    isStaff: false,
    isAdmin: false,
    barMode: '',
    staffAction: '',
    staffActionLabel: '',
    canSupervise: false,
    active: false,
    statusTip: '',
    acting: false,
    actionName: '',
    modal: '',
    replyResult: '',
    replyLen: 0,
    superviseReason: '',
    superviseLen: 0,
    supervisePlaceholder: '',
    superviseDefault: '请物业尽快跟进处理，谢谢！',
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
      this.setData({ loading: false, error: true, errorMessage: '缺少诉求编号，无法查看' });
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
      const res = await request.get('/appeals/' + this._id, null, { silent: true });
      const appeal = format.decorateAppeal(res);
      const user = auth.getUser() || {};
      const isOwner = auth.hasRole('OWNER', user);
      const isStaff = auth.isStaff(user);
      const isAdmin = auth.isAdmin(user);
      const status = res.status;
      const completed = status === 'COMPLETED';
      const staffMeta = STAFF_ACTIONS[status] || null;
      const superviseDefault =
        isAdmin && !isOwner ? '请尽快处理并反馈结果。' : '请物业尽快跟进处理，谢谢！';
      this.setData({
        appeal: appeal,
        timeline: appeal.timeline,
        supervisions: appeal.supervisions,
        loading: false,
        error: false,
        errorMessage: '',
        isOwner: isOwner,
        isStaff: isStaff,
        isAdmin: isAdmin,
        barMode: completed ? '' : isStaff ? 'staff' : isOwner ? 'owner' : '',
        staffAction: staffMeta ? staffMeta.action : '',
        staffActionLabel: staffMeta ? staffMeta.label : '',
        canSupervise: !completed && (isOwner || isAdmin),
        active: !completed,
        statusTip: format.appealTip(status, isStaff),
        superviseDefault: superviseDefault,
        supervisePlaceholder: '请输入督办理由（选填，默认：' + superviseDefault + '）',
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
    else wx.switchTab({ url: '/pages/appeals/list' });
  },

  onShareAppMessage() {
    const appeal = this.data.appeal;
    return {
      title: appeal ? '诉求：' + appeal.title : '诉求详情',
      path: '/pages/appeals/detail?id=' + this._id,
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
    if (field === 'replyResult') patch.replyLen = value.length;
    if (field === 'superviseReason') patch.superviseLen = value.length;
    this.setData(patch);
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

  async onStaffPrimaryTap() {
    if (this.data.acting) return;
    const action = this.data.staffAction;
    if (!action) return;
    if (action === 'reply') {
      this.setData({ modal: 'reply', replyResult: '', replyLen: 0 });
      return;
    }
    let title = '';
    let content = '';
    let confirmText = '确认';
    if (action === 'accept') {
      title = '受理诉求';
      content = '确认受理该诉求并开始跟进？';
      confirmText = '确认受理';
    } else if (action === 'process') {
      title = '开始处理';
      content = '确认已开始处理该诉求？';
      confirmText = '开始处理';
    } else if (action === 'complete') {
      title = '确认办结';
      content = '确认该诉求已处理完毕并办结？办结后流程结束。';
      confirmText = '确认办结';
    }
    const ok = await ui.confirm({ title: title, content: content, confirmText: confirmText });
    if (!ok) return;
    const successText =
      action === 'accept' ? '已受理诉求' : action === 'process' ? '已开始处理' : '诉求已办结';
    this.runAction(
      action,
      request.post('/appeals/' + this._id + '/' + action, {}, { silent: true }),
      successText
    );
  },

  onReplyConfirm() {
    if (this.data.acting) return;
    const result = this.data.replyResult.trim();
    if (result.length < 2) {
      wx.showToast({ title: '请填写处理结果（至少 2 个字）', icon: 'none' });
      return;
    }
    this.runAction(
      'reply',
      request.post('/appeals/' + this._id + '/reply', { result: result }, { silent: true }),
      '处理结果已反馈'
    );
  },

  /* ---------------- 业主 / 管理员操作 ---------------- */

  async onOwnerCompleteTap() {
    if (this.data.acting) return;
    const ok = await ui.confirm({
      title: '确认办结',
      content: '请确认物业已处理完毕，同意办结该诉求？办结后不可再督办。',
      confirmText: '确认办结',
    });
    if (!ok) return;
    this.runAction(
      'complete',
      request.post('/appeals/' + this._id + '/complete', {}, { silent: true }),
      '诉求已办结'
    );
  },

  onSuperviseTap() {
    if (this.data.acting) return;
    this.setData({ modal: 'supervise', superviseReason: '', superviseLen: 0 });
  },

  onSuperviseConfirm() {
    if (this.data.acting) return;
    const reason = this.data.superviseReason.trim() || this.data.superviseDefault;
    this.runAction(
      'supervise',
      request.post('/appeals/' + this._id + '/supervise', { reason: reason }, { silent: true }),
      '督办已提交'
    );
  },

  onCall() {
    const appeal = this.data.appeal || {};
    const phone = appeal.contactPhone || appeal.ownerPhone || '';
    if (!phone) return;
    wx.makePhoneCall({ phoneNumber: phone, fail: function () {} });
  },
});
