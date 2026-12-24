const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');
const nav = require('../../utils/nav');

const ACTIVE_REPAIR = ['PENDING', 'ASSIGNED', 'PROCESSING', 'REWORK'];
const OWNER_OPEN_REPAIR = ['PENDING', 'ASSIGNED', 'PROCESSING', 'PENDING_CONFIRM', 'REWORK', 'CONFIRMED'];
const STAFF_OPEN_REPAIR = ['PENDING', 'ASSIGNED', 'PROCESSING', 'REWORK', 'PENDING_CONFIRM'];

function buildQuickEntries(badges) {
  const defs = [
    { key: 'repairs', label: '报修', emoji: '🔧', tone: 'mint', url: '/pages/repairs/list' },
    { key: 'appeals', label: '诉求', emoji: '💬', tone: 'blue', url: '/pages/appeals/list' },
    { key: 'bills', label: '费用', emoji: '🧾', tone: 'amber', url: '/pages/bills/list' },
    { key: 'announcements', label: '公告', emoji: '📢', tone: 'purple', url: '/pages/announcements/list' },
    { key: 'fund', label: '大修基金', emoji: '🏦', tone: 'teal', url: '/pages/fund/index' },
    { key: 'notifications', label: '消息', emoji: '🔔', tone: 'rose', url: '/pages/notifications/index' },
  ];
  return defs.map(function (def) {
    const badge = Number(badges[def.key]) || 0;
    return Object.assign({}, def, {
      badge: badge,
      badgeText: badge > 99 ? '99+' : badge > 0 ? String(badge) : '',
    });
  });
}

function emptyOwnerStats() {
  return {
    unpaidCount: 0,
    unpaidAmountText: '0.00',
    overdueCount: 0,
    overdueAmountText: '0.00',
    overdueHint: '暂无逾期账单',
    ongoingRepairCount: 0,
    pendingConfirmCount: 0,
  };
}

function emptyStaffStats() {
  return {
    pendingCount: 0,
    processingCount: 0,
    overdueCount: 0,
    pendingAppealCount: 0,
  };
}

Page({
  data: {
    loading: true,
    loaded: false,
    loadError: false,
    partialError: false,
    unreadCount: 0,
    user: null,
    displayName: '',
    roleLabel: '',
    avatarText: '',
    avatarUrl: '',
    communityName: '',
    heroTip: '',
    greeting: '',
    isStaff: false,
    ownerStats: emptyOwnerStats(),
    staffStats: emptyStaffStats(),
    quickEntries: [],
    announcements: [],
    repairs: [],
  },

  onLoad() {
    this._loading = false;
    this._hasData = false;
    if (auth.getUser()) this.applyUser(auth.getUser());
    else this.setData({ greeting: this.greet() });
  },

  onShow() {
    if (!auth.ensureLogin()) return;
    this.loadData();
  },

  onPullDownRefresh() {
    this.loadData().then(
      function () {
        wx.stopPullDownRefresh();
      },
      function () {
        wx.stopPullDownRefresh();
      }
    );
  },

  onRetry() {
    this.loadData();
  },

  onShareAppMessage() {
    return {
      title: '邻里家 · 小区物业便民服务',
      path: '/pages/home/home',
    };
  },

  greet() {
    const hour = new Date().getHours();
    if (hour < 5) return '夜深了';
    if (hour < 11) return '早上好';
    if (hour < 14) return '中午好';
    if (hour < 18) return '下午好';
    return '晚上好';
  },

  applyUser(user) {
    const staff = auth.isStaff(user);
    const admin = auth.isAdmin(user);
    let tip = '报修、缴费、诉求，一站搞定';
    if (admin) tip = '全域视角 · 移动工作台';
    else if (staff) tip = '移动工作台 · 及时响应每一位业主';
    this.setData({
      user: user,
      displayName: auth.getDisplayName(user),
      roleLabel: auth.getRoleLabel(user),
      avatarText: auth.getAvatarText(user),
      avatarUrl: (user && user.avatarUrl) || '',
      communityName: (user && user.communityName) || (admin ? '全部小区' : '邻里家 · 社区服务'),
      heroTip: tip,
      greeting: this.greet(),
      isStaff: staff,
    });
  },

  async loadData() {
    if (this._loading) return;
    this._loading = true;
    if (!this.data.loaded) this.setData({ loading: true, loadError: false });
    else this.setData({ loading: true });
    const opts = { silent: true };
    try {
      let user = auth.getUser();
      if (!user) {
        user = await request.get('/auth/me', null, opts);
        if (user) auth.setUser(user);
      }
      if (!user) throw new Error('登录信息缺失，请重新登录');
      this.applyUser(user);
      const staff = auth.isStaff(user);

      const calls = [
        request.get('/notifications/unread-count', null, opts),
        request.get('/announcements', { page: 1, size: 3, status: 'PUBLISHED' }, opts),
        request.get('/repairs', { page: 1, size: 100 }, opts),
        request.get('/appeals', { page: 1, size: 100 }, opts),
        staff ? Promise.resolve(null) : request.get('/bills', { page: 1, size: 100 }, opts),
      ];
      const results = await Promise.all(
        calls.map(function (call) {
          return call.catch(function () {
            return null;
          });
        })
      );
      const unreadRes = results[0];
      const annRes = results[1];
      const repairRes = results[2];
      const appealRes = results[3];
      const billRes = results[4];

      const core = staff ? [annRes, repairRes, appealRes] : [annRes, repairRes, appealRes, billRes];
      const allFailed = core.every(function (item) {
        return item === null;
      });
      if (allFailed) {
        if (!this._hasData) this.setData({ loadError: true });
        else this.setData({ partialError: true });
        return;
      }

      const unreadCount = unreadRes ? Number(unreadRes.count) || 0 : this.data.unreadCount;
      const announcements = ((annRes && annRes.list) || []).slice(0, 3).map(format.decorateAnnouncement);
      const repairsAll = (repairRes && repairRes.list) || [];
      const appealsAll = (appealRes && appealRes.list) || [];
      const billsAll = (billRes && billRes.list) || [];

      let ownerStats = this.data.ownerStats;
      let staffStats = this.data.staffStats;
      let repairs = [];
      let quickEntries = [];

      if (staff) {
        const pendingCount = repairsAll.filter(function (r) {
          return r.status === 'PENDING';
        }).length;
        const processingCount = repairsAll.filter(function (r) {
          return ['ASSIGNED', 'PROCESSING', 'REWORK'].indexOf(r.status) !== -1;
        }).length;
        const overdueCount = repairsAll.filter(function (r) {
          return r.overdue;
        }).length;
        const pendingAppealCount = appealsAll.filter(function (a) {
          return a.status === 'PENDING';
        }).length;
        staffStats = {
          pendingCount: pendingCount,
          processingCount: processingCount,
          overdueCount: overdueCount,
          pendingAppealCount: pendingAppealCount,
        };
        repairs = repairsAll
          .filter(function (r) {
            return STAFF_OPEN_REPAIR.indexOf(r.status) !== -1;
          })
          .sort(function (a, b) {
            const aw = (a.overdue ? 2 : 0) + (a.escalated ? 1 : 0);
            const bw = (b.overdue ? 2 : 0) + (b.escalated ? 1 : 0);
            if (aw !== bw) return bw - aw;
            return String(b.createdAt || '').localeCompare(String(a.createdAt || ''));
          })
          .slice(0, 3)
          .map(format.decorateRepair);
        quickEntries = buildQuickEntries({
          repairs: pendingCount,
          appeals: pendingAppealCount,
          notifications: unreadCount,
        });
      } else {
        const pendingBills = billsAll.filter(function (b) {
          return b.status === 'UNPAID' || b.status === 'OVERDUE';
        });
        const overdueBills = billsAll.filter(function (b) {
          return b.status === 'OVERDUE';
        });
        const unpaidCount = pendingBills.length;
        const overdueCount = overdueBills.length;
        const overdueAmount = format.sumAmount(overdueBills, 'amount');
        const ongoingRepairCount = repairsAll.filter(function (r) {
          return ACTIVE_REPAIR.indexOf(r.status) !== -1;
        }).length;
        const pendingConfirmCount = repairsAll.filter(function (r) {
          return r.status === 'PENDING_CONFIRM';
        }).length;
        const repliedCount = appealsAll.filter(function (a) {
          return a.status === 'REPLIED';
        }).length;
        const openAppealCount = appealsAll.filter(function (a) {
          return a.status !== 'COMPLETED';
        }).length;
        ownerStats = {
          unpaidCount: unpaidCount,
          unpaidAmountText: format.money(format.sumAmount(pendingBills, 'amount')),
          overdueCount: overdueCount,
          overdueAmountText: format.money(overdueAmount),
          overdueHint:
            overdueCount > 0 ? '其中 ' + overdueCount + ' 笔逾期（¥' + format.money(overdueAmount) + '）' : '暂无逾期账单',
          ongoingRepairCount: ongoingRepairCount,
          pendingConfirmCount: pendingConfirmCount,
        };
        repairs = repairsAll
          .filter(function (r) {
            return OWNER_OPEN_REPAIR.indexOf(r.status) !== -1;
          })
          .slice(0, 2)
          .map(format.decorateRepair);
        quickEntries = buildQuickEntries({
          repairs: pendingConfirmCount || ongoingRepairCount,
          appeals: repliedCount || openAppealCount,
          bills: unpaidCount,
          notifications: unreadCount,
        });
      }

      const partialError = [annRes, repairRes, appealRes, unreadRes].some(function (item) {
        return item === null;
      }) || (!staff && billRes === null);

      this._hasData = true;
      this.setData({
        loaded: true,
        loadError: false,
        partialError: partialError,
        unreadCount: unreadCount,
        announcements: announcements,
        repairs: repairs,
        ownerStats: ownerStats,
        staffStats: staffStats,
        quickEntries: quickEntries,
      });
      const app = getApp();
      if (app && app.setUnreadCount) app.setUnreadCount(unreadCount);
    } catch (err) {
      if (!this._hasData) this.setData({ loadError: true });
      else {
        this.setData({ partialError: true });
        wx.showToast({ title: (err && err.message) || '刷新失败，请稍后重试', icon: 'none' });
      }
    } finally {
      this._loading = false;
      this.setData({ loading: false });
    }
  },

  onQuickTap(e) {
    const url = e.currentTarget.dataset.url;
    if (url) nav.navigateByLink(url);
  },

  goProfile() {
    wx.switchTab({ url: '/pages/profile/index' });
  },

  goBills() {
    wx.switchTab({ url: '/pages/bills/list' });
  },

  goAnnouncements() {
    wx.navigateTo({ url: '/pages/announcements/list' });
  },

  goRepairs() {
    wx.switchTab({ url: '/pages/repairs/list' });
  },

  goOngoingRepairs() {
    nav.setIntent('repairs', { status: '', overdueOnly: false });
    wx.switchTab({ url: '/pages/repairs/list' });
  },

  goPendingConfirmRepairs() {
    nav.setIntent('repairs', { status: 'PENDING_CONFIRM', overdueOnly: false });
    wx.switchTab({ url: '/pages/repairs/list' });
  },

  goPendingRepairs() {
    nav.setIntent('repairs', { status: 'PENDING', overdueOnly: false });
    wx.switchTab({ url: '/pages/repairs/list' });
  },

  goProcessingRepairs() {
    // 处理中 = 已派工 / 维修中 / 返工，API 仅支持单状态筛选，这里进入全部工单列表查看
    nav.setIntent('repairs', { status: '', overdueOnly: false });
    wx.switchTab({ url: '/pages/repairs/list' });
  },

  goOverdueRepairs() {
    nav.setIntent('repairs', { status: '', overdueOnly: true });
    wx.switchTab({ url: '/pages/repairs/list' });
  },

  goPendingAppeals() {
    nav.setIntent('appeals', { type: '', status: 'PENDING' });
    wx.switchTab({ url: '/pages/appeals/list' });
  },

  onEmptyRepairAction() {
    if (this.data.isStaff) {
      this.goRepairs();
      return;
    }
    wx.navigateTo({ url: '/pages/repairs/create' });
  },
});
