/**
 * 小区物业便民服务 · 微信小程序入口
 * -------------------------------------------------
 * globalData:
 *   user        当前登录用户（与 storage 同步）
 *   unreadCount 未读消息数（首页 / 我的 / 消息中心共用）
 *   intents     首页统计卡 → 列表页筛选的一次性意图
 */
const config = require('./config/index');
const auth = require('./utils/auth');
const request = require('./utils/request');

App({
  globalData: {
    user: null,
    unreadCount: 0,
    intents: {},
    version: config.version,
  },

  onLaunch() {
    const cached = auth.getUser();
    if (cached) this.globalData.user = cached;
    // 启动时静默校验 token；不强制跳转，由登录页 / 各业务页面根据结果自行处理。
    this.sessionPromise = this.checkLogin();
  },

  /**
   * 校验当前 token 是否有效（GET /auth/me）。
   * 401 时清除本地登录态但不跳转（skipAuthRedirect），由调用方决定去向。
   */
  checkLogin() {
    if (!auth.getToken()) return Promise.resolve(null);
    return request
      .get('/auth/me', null, { silent: true, skipAuthRedirect: true })
      .then(function (user) {
        if (user) {
          auth.setUser(user);
          this.globalData.user = user;
        }
        return user || null;
      }.bind(this))
      .catch(function (err) {
        if (err && (err.statusCode === 401 || err.code === 401)) {
          auth.clearAuth();
          this.globalData.user = null;
          this.globalData.unreadCount = 0;
        }
        return null;
      }.bind(this));
  },

  /** 拉取未读消息数并同步全局状态 / tabBar 角标 */
  refreshUnread() {
    if (!auth.getToken()) {
      this.setUnreadCount(0);
      return Promise.resolve(0);
    }
    return request
      .get('/notifications/unread-count', null, { silent: true, skipAuthRedirect: true })
      .then(function (res) {
        const count = Number(res && res.count) || 0;
        this.setUnreadCount(count);
        return count;
      }.bind(this))
      .catch(function () {
        return this.globalData.unreadCount || 0;
      }.bind(this));
  },

  setUnreadCount(count) {
    const value = Math.max(0, Number(count) || 0);
    this.globalData.unreadCount = value;
    this.syncTabBadge(value);
  },

  isOnTabPage() {
    try {
      const pages = getCurrentPages();
      const top = pages && pages.length ? pages[pages.length - 1] : null;
      if (!top || !top.route) return false;
      return config.tabPages.indexOf('/' + top.route) !== -1;
    } catch (e) {
      return false;
    }
  },

  syncTabBadge(count) {
    if (!this.isOnTabPage()) return;
    try {
      if (count > 0) {
        wx.setTabBarBadge({
          index: 0,
          text: count > 99 ? '99+' : String(count),
          fail: function () {},
        });
      } else {
        wx.removeTabBarBadge({ index: 0, fail: function () {} });
      }
    } catch (e) {
      // tabBar 角标失败不影响业务
    }
  },

  /** 退出登录 / 登录失效时清理全局态（storage 由 auth.clearAuth 清理） */
  clearSession() {
    auth.clearAuth();
    this.globalData.user = null;
    this.globalData.unreadCount = 0;
    this.globalData.intents = {};
    try {
      wx.removeTabBarBadge({ index: 0, fail: function () {} });
    } catch (e) {
      // ignore
    }
  },
});
