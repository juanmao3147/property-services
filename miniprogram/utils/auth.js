/**
 * 登录态与角色工具
 * -------------------------------------------------
 * - token / user 持久化在本地存储（storage key 带 property_mp_ 前缀）；
 * - 角色判断集中在此，页面不直接解析 roles 数组；
 * - setUser 会同步 app.globalData.user，避免各页面重复读取。
 */
const TOKEN_KEY = 'property_mp_token';
const USER_KEY = 'property_mp_user';

const ROLE_LABELS = {
  OWNER: '业主',
  STAFF: '物业工作人员',
  ADMIN: '系统管理员',
};

function storageGet(key) {
  try {
    return wx.getStorageSync(key);
  } catch (e) {
    return '';
  }
}

function storageSet(key, value) {
  try {
    wx.setStorageSync(key, value);
  } catch (e) {
    // storage 不可用时静默降级（当次页面仍可用内存数据）
  }
}

function storageRemove(key) {
  try {
    wx.removeStorageSync(key);
  } catch (e) {
    // ignore
  }
}

function getToken() {
  const token = storageGet(TOKEN_KEY);
  return typeof token === 'string' ? token : '';
}

function setToken(token) {
  if (token) storageSet(TOKEN_KEY, String(token));
  else storageRemove(TOKEN_KEY);
}

function removeToken() {
  storageRemove(TOKEN_KEY);
}

function getUser() {
  const raw = storageGet(USER_KEY);
  if (!raw) return null;
  if (typeof raw === 'object') return raw;
  try {
    return JSON.parse(raw);
  } catch (e) {
    return null;
  }
}

function syncGlobalUser(user) {
  try {
    const app = getApp();
    if (app && app.globalData) app.globalData.user = user || null;
  } catch (e) {
    // 某些早期生命周期阶段 getApp 可能不可用
  }
}

function setUser(user) {
  if (!user) {
    storageRemove(USER_KEY);
    syncGlobalUser(null);
    return null;
  }
  storageSet(USER_KEY, user);
  syncGlobalUser(user);
  return user;
}

function removeUser() {
  storageRemove(USER_KEY);
  syncGlobalUser(null);
}

/** 登录成功后统一落库：token + user */
function setSession(authData) {
  if (!authData || !authData.token) return null;
  setToken(authData.token);
  if (authData.user) setUser(authData.user);
  return authData.user || null;
}

function clearAuth() {
  removeToken();
  removeUser();
}

function getRoles(user) {
  const target = user === undefined ? getUser() : user;
  return (target && Array.isArray(target.roles) && target.roles) || [];
}

function hasRole(role, user) {
  return getRoles(user).indexOf(role) !== -1;
}

function isOwner(user) {
  return hasRole('OWNER', user);
}

function isAdmin(user) {
  return hasRole('ADMIN', user);
}

/** 物业工作人员 / 管理员：可进入移动工作台处理工单与诉求 */
function isStaff(user) {
  const roles = getRoles(user);
  return roles.indexOf('STAFF') !== -1 || roles.indexOf('ADMIN') !== -1;
}

function canUseAdmin(user) {
  return isStaff(user);
}

function getRoleLabels(user) {
  return getRoles(user).map(function (role) {
    return ROLE_LABELS[role] || role;
  });
}

/** 展示用的主角色名（管理员优先，其次物业，再业主） */
function getRoleLabel(user) {
  const roles = getRoles(user);
  if (roles.indexOf('ADMIN') !== -1) return ROLE_LABELS.ADMIN;
  if (roles.indexOf('STAFF') !== -1) return ROLE_LABELS.STAFF;
  if (roles.indexOf('OWNER') !== -1) return ROLE_LABELS.OWNER;
  return '访客';
}

function getDisplayName(user) {
  const target = user === undefined ? getUser() : user;
  if (!target) return '用户';
  return target.realName || target.nickname || target.username || '用户';
}

/** 头像占位：姓名首字 */
function getAvatarText(user) {
  const name = getDisplayName(user);
  return name ? name.slice(0, 1) : '友';
}

function goLogin(query) {
  wx.reLaunch({ url: '/pages/login/login' + (query || '') });
}

/**
 * 需要登录的页面在 onShow 中调用。
 * 未登录时 reLaunch 到登录页并返回 false，页面应直接 return。
 */
function ensureLogin() {
  if (getToken()) return true;
  goLogin();
  return false;
}

module.exports = {
  ROLE_LABELS: ROLE_LABELS,
  getToken: getToken,
  setToken: setToken,
  removeToken: removeToken,
  getUser: getUser,
  setUser: setUser,
  removeUser: removeUser,
  setSession: setSession,
  clearAuth: clearAuth,
  getRoles: getRoles,
  hasRole: hasRole,
  isOwner: isOwner,
  isAdmin: isAdmin,
  isStaff: isStaff,
  canUseAdmin: canUseAdmin,
  getRoleLabels: getRoleLabels,
  getRoleLabel: getRoleLabel,
  getDisplayName: getDisplayName,
  getAvatarText: getAvatarText,
  goLogin: goLogin,
  ensureLogin: ensureLogin,
};
