const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');

function emptySummary() {
  return {
    depositTotalText: '0.00',
    expenditureTotalText: '0.00',
    balanceText: '0.00',
    differenceText: '0.00',
    depositCount: 0,
    expenditureCount: 0,
    balanced: true,
  };
}

Page({
  data: {
    loading: true,
    loaded: false,
    error: false,
    errorMessage: '',
    switching: false,
    loggedIn: false,
    communityId: null,
    selectedBuildingId: 0,
    buildings: [],
    deposits: [],
    expenditures: [],
    summary: emptySummary(),
    checkedAtText: '',
    scopeText: '全部小区 · 全部楼栋',
  },

  onLoad() {
    this._firstShow = true;
    this._seq = 0;
    this._loggedIn = false;
    this._communityId = null;
    this._selectedBuildingId = 0;
    this.init();
  },

  onShow() {
    if (this._firstShow) {
      this._firstShow = false;
      return;
    }
    if (this.data.loaded && !this.data.switching) this.reload({ silent: true });
  },

  onPullDownRefresh() {
    this.reload().then(
      function () {
        wx.stopPullDownRefresh();
      },
      function () {
        wx.stopPullDownRefresh();
      }
    );
  },

  /** 登录态可选：有登录态优先取用户小区；未登录 / 无小区则展示全量公开数据 */
  async init() {
    let user = null;
    if (auth.getToken()) {
      user = auth.getUser();
      if (!user) {
        try {
          user = await request.get('/auth/me', null, { silent: true, skipAuthRedirect: true });
          if (user) auth.setUser(user);
        } catch (e) {
          user = null;
        }
      }
    }
    this._loggedIn = !!user;
    this._communityId = user && user.communityId ? user.communityId : null;
    this.setData({
      loggedIn: this._loggedIn,
      communityId: this._communityId,
    });
    await this.reload();
  },

  fetchFund(buildingId) {
    const params = {};
    if (this._communityId) params.communityId = this._communityId;
    if (buildingId) params.buildingId = buildingId;
    // 公示接口为公开接口：不携带 Authorization，避免过期 token 影响公开访问
    return request.get('/fund/public', params, { silent: true, auth: false });
  },

  applyData(res) {
    const summary = (res && res.summary) || {};
    const rawBuildings = (res && res.buildings) || [];
    const buildings = rawBuildings.map(function (b) {
      const balanced = b.balanced !== false;
      return Object.assign({}, b, {
        depositTotalText: format.money(b.depositTotal),
        expenditureTotalText: format.money(b.expenditureTotal),
        balanceText: format.money(b.balance),
        differenceText: format.money(b.difference),
        balanced: balanced,
        balanceTone: balanced ? 'success' : 'danger',
        depositCount: Number(b.depositCount) || 0,
        expenditureCount: Number(b.expenditureCount) || 0,
      });
    });
    const deposits = ((res && res.deposits) || []).map(function (d) {
      return Object.assign({}, d, {
        amountText: format.money(d.amount),
        dateText: format.formatDate(d.depositDate),
      });
    });
    const expenditures = ((res && res.expenditures) || []).map(function (e) {
      return Object.assign({}, e, {
        amountText: format.money(e.amount),
        dateText: format.formatDate(e.expenseDate),
      });
    });

    const wantedId = this._selectedBuildingId || 0;
    const selected =
      buildings.filter(function (b) {
        return b.buildingId === wantedId;
      })[0] || null;
    if (wantedId && !selected) this._selectedBuildingId = 0;

    let scopeText = '全部小区 · 全部楼栋';
    if (selected) {
      scopeText =
        (selected.communityName ? selected.communityName + ' · ' : '') + selected.buildingName;
    } else if (this._communityId && buildings.length) {
      scopeText = (buildings[0].communityName || '本小区') + ' · 全部楼栋';
    } else if (this._communityId && !buildings.length) {
      scopeText = '本小区';
    }

    const balanced = summary.balanced !== false;
    this.setData({
      summary: {
        depositTotalText: format.money(summary.depositTotal),
        expenditureTotalText: format.money(summary.expenditureTotal),
        balanceText: format.money(summary.balance),
        differenceText: format.money(summary.difference),
        depositCount: Number(summary.depositCount) || 0,
        expenditureCount: Number(summary.expenditureCount) || 0,
        balanced: balanced,
      },
      buildings: buildings,
      deposits: deposits,
      expenditures: expenditures,
      checkedAtText: format.formatDateTime(res && res.checkedAt),
      scopeText: scopeText,
      selectedBuildingId: selected ? selected.buildingId : 0,
    });
  },

  async reload(opts) {
    const silent = !!(opts && opts.silent);
    const seq = ++this._seq;
    if (!this.data.loaded) this.setData({ loading: true, error: false, errorMessage: '' });
    try {
      const res = await this.fetchFund(this._selectedBuildingId);
      if (seq !== this._seq) return;
      this.applyData(res);
      this.setData({ loading: false, loaded: true, error: false, errorMessage: '' });
    } catch (err) {
      if (seq !== this._seq) return;
      this.setData({ loading: false });
      if (!this.data.loaded) {
        this.setData({
          error: true,
          errorMessage: (err && err.message) || '公示数据加载失败，请稍后重试',
        });
      } else if (!silent) {
        wx.showToast({ title: (err && err.message) || '刷新失败，请稍后重试', icon: 'none' });
      }
    }
  },

  async onSelectBuilding(e) {
    const id = Number(e.currentTarget.dataset.id) || 0;
    if (this.data.switching || id === this._selectedBuildingId) return;
    const prev = this._selectedBuildingId;
    this._selectedBuildingId = id;
    this.setData({ selectedBuildingId: id, switching: true });
    try {
      const res = await this.fetchFund(id);
      this.applyData(res);
    } catch (err) {
      this._selectedBuildingId = prev;
      this.setData({ selectedBuildingId: prev });
      wx.showToast({ title: (err && err.message) || '加载失败，请重试', icon: 'none' });
    } finally {
      this.setData({ switching: false });
    }
  },

  onRetry() {
    this.reload();
  },

  onLoginTap() {
    wx.navigateTo({ url: '/pages/login/login' });
  },

  onShareAppMessage() {
    return {
      title: '大修基金公示 · 缴存、支出与楼栋余额公开透明',
      path: '/pages/fund/index',
    };
  },
});
