const config = require('../../config/index');
const auth = require('../../utils/auth');
const request = require('../../utils/request');

Page({
  data: {
    accounts: [],
    useMockLogin: true,
    checking: false,
    expired: false,
    loadingCode: '',
    wechatLoading: false,
  },

  onLoad(options) {
    this._logging = false;
    this.setData({
      accounts: config.demoAccounts,
      useMockLogin: config.useMockLogin,
      expired: !!(options && options.expired === '1'),
    });
    this.bootstrap();
  },

  /** 已有 token：校验 /auth/me，成功则自动进入首页；失败则停留在登录页 */
  async bootstrap() {
    if (!auth.getToken()) return;
    this.setData({ checking: true });
    try {
      const app = getApp();
      let user = null;
      if (app && app.sessionPromise) {
        user = await app.sessionPromise;
      }
      if (!user && auth.getToken()) {
        user = await request
          .get('/auth/me', null, { silent: true, skipAuthRedirect: true })
          .catch(function () {
            return null;
          });
        if (user) auth.setUser(user);
      }
      if (user) {
        wx.switchTab({ url: '/pages/home/home' });
        return;
      }
      // 401 时 request 已清除登录态；若仍保留 token，多为网络抖动，保留登录态避免误清
      if (auth.getToken()) {
        wx.showToast({ title: '自动登录失败，请检查网络后重试', icon: 'none', duration: 2200 });
      }
    } catch (e) {
      // 自动登录校验失败不阻塞登录页
    } finally {
      this.setData({ checking: false });
    }
  },

  onAccountTap(e) {
    if (this.data.loadingCode || this.data.wechatLoading) return;
    const code = e.currentTarget.dataset.code;
    if (!code) return;
    this.login(code, false);
  },

  onWechatLogin() {
    if (this.data.wechatLoading || this.data.loadingCode) return;
    this.setData({ wechatLoading: true });
    const self = this;
    wx.login({
      success(res) {
        if (res && res.code) {
          self.login(res.code, true);
        } else {
          self.setData({ wechatLoading: false });
          wx.showToast({ title: '微信登录失败，请重试', icon: 'none' });
        }
      },
      fail() {
        self.setData({ wechatLoading: false });
        wx.showToast({ title: '微信登录失败，请重试', icon: 'none' });
      },
    });
  },

  async login(code, isWechat) {
    if (this._logging) return;
    this._logging = true;
    this.setData(isWechat ? { wechatLoading: true } : { loadingCode: code });
    try {
      const res = await request.post('/auth/wechat-login', { code: code }, { auth: false, silent: true });
      if (!res || !res.token) throw new Error('登录返回数据异常，请稍后重试');
      auth.setSession(res);
      const app = getApp();
      if (app) {
        app.globalData.user = res.user || null;
        app.globalData.intents = {};
        if (app.refreshUnread) app.refreshUnread();
      }
      this.setData({ loadingCode: '', wechatLoading: false, expired: false });
      wx.showToast({ title: '登录成功', icon: 'success', duration: 900 });
      wx.switchTab({ url: '/pages/home/home' });
    } catch (err) {
      this.setData({ loadingCode: '', wechatLoading: false });
      let message = (err && err.message) || '登录失败，请稍后重试';
      if (message.length > 28) message = message.slice(0, 27) + '…';
      wx.showToast({ title: message, icon: 'none', duration: 2600 });
    } finally {
      this._logging = false;
    }
  },

  onPublicFundTap() {
    wx.navigateTo({ url: '/pages/fund/index?from=login' });
  },

  onShareAppMessage() {
    return {
      title: '邻里家 · 小区物业便民服务',
      path: '/pages/login/login',
    };
  },
});
