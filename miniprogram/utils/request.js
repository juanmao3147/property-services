/**
 * wx.request Promise 封装
 * -------------------------------------------------
 * - 自动拼接 baseUrl 与 query 参数（对象序列化，跳过 undefined / null / ''）；
 * - 自动携带 Authorization: Bearer <token>（auth: false 可关闭）；
 * - 统一 HTTP / 业务 code 错误：默认 wx.showToast，可传 silent: true 由页面自行处理；
 * - 401：清 token / user，并 reLaunch 登录页（防重复跳转；skipAuthRedirect 可关闭）；
 * - 简单并发队列，确保不超过微信 10 个并发请求的上限。
 *
 * 用法：
 *   request.get('/repairs', { page: 1, size: 10 }, { silent: true })
 *   request.post('/repairs', { roomId: 1, ... })
 */
const config = require('../config/index');
const auth = require('./auth');

const MAX_CONCURRENT = config.maxConcurrentRequests || 8;
const pendingQueue = [];
let activeCount = 0;
let redirecting = false;

const STATUS_TEXT = {
  400: '请求参数有误，请检查后重试',
  401: '登录已失效，请重新登录',
  403: '暂无权限执行该操作',
  404: '请求的资源不存在',
  409: '当前状态已变化，请刷新后重试',
  500: '服务器繁忙，请稍后重试',
  502: '微信服务暂不可用，请稍后重试',
  503: '服务暂不可用，请稍后重试',
};

function encodeValue(value) {
  return encodeURIComponent(value === undefined || value === null ? '' : String(value));
}

/** 对象 → query string（数组按重复 key 展开；空值跳过） */
function buildQuery(params) {
  if (!params || typeof params !== 'object') return '';
  const parts = [];
  Object.keys(params).forEach(function (key) {
    const value = params[key];
    if (value === undefined || value === null || value === '') return;
    if (Array.isArray(value)) {
      value.forEach(function (item) {
        if (item !== undefined && item !== null && item !== '') {
          parts.push(encodeValue(key) + '=' + encodeValue(item));
        }
      });
    } else {
      parts.push(encodeValue(key) + '=' + encodeValue(value));
    }
  });
  return parts.join('&');
}

function buildUrl(url, params) {
  let full = String(url || '');
  if (!/^https?:\/\//i.test(full)) {
    full = config.baseUrl + (full.charAt(0) === '/' ? full : '/' + full);
  }
  const query = buildQuery(params);
  if (query) full += (full.indexOf('?') === -1 ? '?' : '&') + query;
  return full;
}

function createError(message, statusCode, body, type) {
  const err = new Error(message || '请求失败');
  err.statusCode = statusCode || 0;
  err.code = body && typeof body.code === 'number' ? body.code : statusCode || 0;
  err.body = body || null;
  err.type = type || 'HTTP';
  return err;
}

function notifyError(err, opts) {
  if (opts && opts.silent) return;
  let title = (err && err.message) || '请求失败';
  if (title.length > 30) title = title.slice(0, 29) + '…';
  wx.showToast({ title: title, icon: 'none', duration: 2400 });
}

/** 401 统一处理：清登录态 → 防重复 reLaunch 登录页 */
function handleUnauthorized(opts) {
  auth.clearAuth();
  if (opts && opts.skipAuthRedirect) return;
  if (redirecting) return;
  let route = '';
  try {
    const pages = getCurrentPages();
    const top = pages && pages.length ? pages[pages.length - 1] : null;
    route = top && top.route ? '/' + top.route : '';
  } catch (e) {
    route = '';
  }
  if (route === '/pages/login/login') return;
  redirecting = true;
  const release = function () {
    setTimeout(function () {
      redirecting = false;
    }, 1200);
  };
  wx.reLaunch({
    url: '/pages/login/login?expired=1',
    complete: release,
    fail: release,
  });
}

/** 并发队列：任何时刻最多 MAX_CONCURRENT 个 wx.request */
function enqueue(task) {
  return new Promise(function (resolve, reject) {
    const start = function () {
      activeCount += 1;
      let finished = false;
      const finish = function (handler, value) {
        if (finished) return;
        finished = true;
        activeCount -= 1;
        handler(value);
        const next = pendingQueue.shift();
        if (next) next();
      };
      task().then(
        function (value) {
          finish(resolve, value);
        },
        function (error) {
          finish(reject, error);
        }
      );
    };
    if (activeCount < MAX_CONCURRENT) start();
    else pendingQueue.push(start);
  });
}

function request(options) {
  const opts = options || {};
  if (!opts.url) {
    return Promise.reject(createError('缺少请求地址', 0, null, 'CLIENT'));
  }
  const method = String(opts.method || 'GET').toUpperCase();
  const header = Object.assign(
    { 'Content-Type': 'application/json', Accept: 'application/json' },
    opts.header || {}
  );
  if (opts.auth !== false) {
    const token = auth.getToken();
    if (token) header.Authorization = 'Bearer ' + token;
  }
  const url = buildUrl(opts.url, opts.params);
  const data = opts.data;

  return enqueue(function () {
    return new Promise(function (resolve, reject) {
      wx.request({
        url: url,
        method: method,
        data: data,
        header: header,
        timeout: opts.timeout || config.requestTimeout,
        success: function (res) {
          const statusCode = res.statusCode || 0;
          let body = res.data;
          if (typeof body === 'string') {
            try {
              body = JSON.parse(body);
            } catch (e) {
              // 非 JSON 响应，保留原文
            }
          }
          const isObj = body && typeof body === 'object';

          if (statusCode === 401 || (isObj && body.code === 401)) {
            const err = createError(
              (isObj && body.message) || '登录已失效，请重新登录',
              401,
              isObj ? body : null,
              'UNAUTHORIZED'
            );
            handleUnauthorized(opts);
            reject(err);
            return;
          }

          if (statusCode >= 200 && statusCode < 300) {
            if (isObj && typeof body.code === 'number' && body.code !== 0) {
              const err = createError(body.message || '操作失败', body.code, body, 'BUSINESS');
              notifyError(err, opts);
              reject(err);
              return;
            }
            resolve(isObj && Object.prototype.hasOwnProperty.call(body, 'data') ? body.data : body);
            return;
          }

          const message =
            (isObj && body && body.message) || STATUS_TEXT[statusCode] || '请求失败（' + statusCode + '）';
          const err = createError(message, statusCode, isObj ? body : null, 'HTTP');
          notifyError(err, opts);
          reject(err);
        },
        fail: function (raw) {
          const errMsg = (raw && raw.errMsg) || '';
          const isTimeout = /timeout/i.test(errMsg);
          const err = createError(
            isTimeout ? '请求超时，请稍后重试' : '网络异常，请检查网络后重试',
            0,
            null,
            isTimeout ? 'TIMEOUT' : 'NETWORK'
          );
          notifyError(err, opts);
          reject(err);
        },
      });
    });
  });
}

function get(url, params, options) {
  return request(Object.assign({ url: url, method: 'GET', params: params || {} }, options || {}));
}

function post(url, data, options) {
  return request(Object.assign({ url: url, method: 'POST', data: data || {} }, options || {}));
}

function put(url, data, options) {
  return request(Object.assign({ url: url, method: 'PUT', data: data || {} }, options || {}));
}

function del(url, params, options) {
  return request(Object.assign({ url: url, method: 'DELETE', params: params || {} }, options || {}));
}

module.exports = {
  request: request,
  get: get,
  post: post,
  put: put,
  del: del,
  buildQuery: buildQuery,
  buildUrl: buildUrl,
};
