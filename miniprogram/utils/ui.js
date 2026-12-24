/**
 * 轻量交互封装：统一确认弹窗与 toast 参数
 */

/** wx.showModal 的 Promise 版本，resolve(true) 表示用户确认 */
function confirm(options) {
  const opts = options || {};
  return new Promise(function (resolve) {
    wx.showModal({
      title: opts.title || '提示',
      content: opts.content || '',
      confirmText: opts.confirmText || '确认',
      cancelText: opts.cancelText || '取消',
      confirmColor: opts.confirmColor || '#0f8a6c',
      cancelColor: '#6b7d77',
      success: function (res) {
        resolve(!!res.confirm);
      },
      fail: function () {
        resolve(false);
      },
    });
  });
}

function toast(title, icon) {
  wx.showToast({
    title: title || '',
    icon: icon || 'none',
    duration: icon === 'success' ? 1500 : 2200,
  });
}

function success(title) {
  toast(title || '操作成功', 'success');
}

module.exports = {
  confirm: confirm,
  toast: toast,
  success: success,
};
