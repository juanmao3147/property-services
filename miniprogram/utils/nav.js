/**
 * 页面跳转与首页 → 列表筛选意图
 * -------------------------------------------------
 * 消息 link 可能指向 tabBar 页面（如 /pages/bills/list）或普通页面：
 * - tabBar 页面：wx.switchTab（不能带 query）
 * - 普通页面：wx.navigateTo，失败时回退 reLaunch
 */
const config = require('../config/index');

const TAB_PATHS = (config.tabPages || []).slice();

function normalizeLink(link) {
  let value = String(link || '').trim();
  if (!value) return '';
  if (value.charAt(0) !== '/') value = '/' + value;
  return value;
}

function isTabLink(link) {
  const path = normalizeLink(link).split('?')[0];
  return TAB_PATHS.indexOf(path) !== -1;
}

function navigateByLink(rawLink) {
  const link = normalizeLink(rawLink);
  if (!link) return false;
  const path = link.split('?')[0];
  if (TAB_PATHS.indexOf(path) !== -1) {
    wx.switchTab({
      url: path,
      fail: function () {
        wx.reLaunch({ url: path });
      },
    });
    return true;
  }
  wx.navigateTo({
    url: link,
    fail: function () {
      wx.reLaunch({ url: link });
    },
  });
  return true;
}

/**
 * 首页统计卡 → 列表页筛选：放在 app.globalData.intents 中一次性消费。
 * 例：nav.setIntent('repairs', { status: 'PENDING' }) 后 wx.switchTab('/pages/repairs/list')
 */
function setIntent(name, value) {
  try {
    const app = getApp();
    if (app && app.globalData) {
      if (!app.globalData.intents) app.globalData.intents = {};
      app.globalData.intents[name] = value;
    }
  } catch (e) {
    // ignore
  }
}

function takeIntent(name) {
  try {
    const app = getApp();
    if (app && app.globalData && app.globalData.intents) {
      const intents = app.globalData.intents;
      if (Object.prototype.hasOwnProperty.call(intents, name)) {
        const value = intents[name];
        delete intents[name];
        return value;
      }
    }
  } catch (e) {
    // ignore
  }
  return undefined;
}

module.exports = {
  isTabLink: isTabLink,
  navigateByLink: navigateByLink,
  setIntent: setIntent,
  takeIntent: takeIntent,
};
