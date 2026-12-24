const config = require('../../config/index');
const auth = require('../../utils/auth');
const request = require('../../utils/request');
const nav = require('../../utils/nav');
const ui = require('../../utils/ui');

function buildEntries(unreadCount) {
  const badgeText = unreadCount > 99 ? '99+' : unreadCount > 0 ? String(unreadCount) : '';
  return [
    {
      key: 'announcements',
      icon: '📢',
      tone: 'purple',
      title: '我的公告',
      desc: '查看小区公告与装修通知',
      url: '/pages/announcements/list',
      badgeText: '',
    },
    {
      key: 'fund',
      icon: '🏦',
      tone: 'teal',
      title: '大修基金公示',
      desc: '缴存、支出与楼栋余额公开透明',
      url: '/pages/fund/index',
      badgeText: '',
    },
    {
      key: 'notifications',
      icon: '🔔',
      tone: 'amber',
      title: '消息中心',
      desc: '工单、账单与公告提醒',
      url: '/pages/notifications/index',
      badgeText: badgeText,
    },
    {
      key: 'about',
      icon: '📖',
      tone: 'blue',
      title: '关于与使用说明',
      desc: '功能介绍、演示账号与常见问题',
      url: '/pages/about/index',
      badgeText: '',
    },
  ];
}

Page({
  data: {
    user: null,
    displayName: '',
    roleLabel: '',
    roleTags: [],
    communityName: '',
    phone: '',
    username: '',
    avatarText: '',
    avatarUrl: '',
    isStaff: false,
    isMock: config.useMockLogin,
    version: config.version,
    unreadCount: 0,
    entries: buildEntries(0),
    loggingOut: false,
  },

  onLoad() {
    this._loggingOut = false;
    this.setData({ isMock: config.useMockLogin, version: config.version });
  },

  onShow() {
    if (!auth.ensureLogin()) return;
    const cached = auth.getUser();
    if (cached) this.applyUser(cached);
    this.refresh();
  },

  onPullDownRefresh() {
    this.refresh().then(
      function () {
        wx.stopPullDownRefresh();
      },
      function () {
        wx.stopPullDownRefresh();
      }
    );
  },

  applyUser(user) {
    const roleLabels = auth.getRoleLabels(user);
    const roleTags = roleLabels.map(function (label, index) {
      return { key: 'role-' + index, label: label };
    });
    this.setData({
      user: user,
      displayName: auth.getDisplayName(user),
      roleLabel: auth.getRoleLabel(user),
      roleTags: roleTags,
      communityName:
        (user && user.communityName) || (auth.isAdmin(user) ? '全部小区' : '未绑定小区'),
      phone: (user && user.phone) || '',
      username: (user && user.username) || '',
      avatarText: auth.getAvatarText(user),
      avatarUrl: (user && user.avatarUrl) || '',
      isStaff: auth.isStaff(user),
    });
  },

  applyUnread(count) {
    this.setData({ unreadCount: count, entries: buildEntries(count) });
    const app = getApp();
    if (app && app.setUnreadCount) app.setUnreadCount(count);
  },

  async refresh() {
    try {
      const me = await request.get('/auth/me', null, { silent: true });
      if (me) {
        auth.setUser(me);
        this.applyUser(me);
      }
    } catch (err) {
      // 401 时 request 已统一 reLaunch 登录页
    }
    try {
      const res = await request.get('/notifications/unread-count', null, { silent: true });
      this.applyUnread(Number(res && res.count) || 0);
    } catch (err) {
      // 未读数失败不阻塞页面
    }
  },

  onEntryTap(e) {
    const url = e.currentTarget.dataset.url;
    if (url) nav.navigateByLink(url);
  },

  async onLogout() {
    if (this._loggingOut) return;
    const ok = await ui.confirm({
      title: '退出登录',
      content: '确定要退出当前账号吗？退出后需重新登录。',
      confirmText: '退出登录',
      confirmColor: '#d64545',
    });
    if (!ok) return;
    this.doLogout();
  },

  async onSwitchAccount() {
    if (this._loggingOut) return;
    const ok = await ui.confirm({
      title: '切换演示身份',
      content: '将退出当前账号并返回登录页，重新选择演示身份。',
      confirmText: '去切换',
    });
    if (!ok) return;
    this.doLogout();
  },

  async doLogout() {
    if (this._loggingOut) return;
    this._loggingOut = true;
    this.setData({ loggingOut: true });
    try {
      await request.post('/auth/logout', {}, { silent: true, skipAuthRedirect: true });
    } catch (err) {
      // 无状态注销：即使接口失败，本地也清理登录态
    }
    const app = getApp();
    if (app && app.clearSession) app.clearSession();
    else auth.clearAuth();
    this._loggingOut = false;
    this.setData({ loggingOut: false });
    wx.reLaunch({ url: '/pages/login/login' });
  },

  onShareAppMessage() {
    return {
      title: '邻里家 · 小区物业便民服务',
      path: '/pages/login/login',
    };
  },
});
