/**
 * 订阅消息辅助
 * -------------------------------------------------
 * - 仅在 config.subscribeTemplateIds 配置了模板 ID 时才调用 wx.requestSubscribeMessage；
 * - 用户拒绝 / 接口不可用 / 调用失败全部静默，不影响业务主流程；
 * - 需在用户点击事件中调用（wx.requestSubscribeMessage 要求手势触发）。
 */
const config = require('../config/index');

function requestSubscribe(templateIds) {
  const ids = Array.isArray(templateIds) && templateIds.length ? templateIds : config.subscribeTemplateIds;
  return new Promise(function (resolve) {
    if (!ids || !ids.length) {
      resolve({ skipped: true });
      return;
    }
    if (typeof wx.requestSubscribeMessage !== 'function') {
      resolve({ skipped: true });
      return;
    }
    try {
      wx.requestSubscribeMessage({
        tmplIds: ids.slice(0, 3),
        success: function (res) {
          resolve({ skipped: false, result: res });
        },
        fail: function () {
          resolve({ skipped: true, failed: true });
        },
      });
    } catch (e) {
      resolve({ skipped: true, failed: true });
    }
  });
}

module.exports = {
  requestSubscribe: requestSubscribe,
};
