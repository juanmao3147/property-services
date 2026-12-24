const config = require('../../config/index');
const auth = require('../../utils/auth');
const request = require('../../utils/request');
const format = require('../../utils/format');
const subscribe = require('../../utils/subscribe');

const PHONE_RE = /^1[3-9]\d{9}$/;

Page({
  data: {
    blocked: false,
    loadingRooms: true,
    roomsError: false,
    rooms: [],
    roomOptions: [],
    roomIndex: 0,
    categories: [],
    categoryIndex: 0,
    category: '',
    urgency: 'NORMAL',
    urgencyOptions: [
      { value: 'NORMAL', label: '普通', desc: '一般故障，可安排上门' },
      { value: 'URGENT', label: '紧急', desc: '影响正常生活，请尽快处理' },
    ],
    title: '',
    description: '',
    descLength: 0,
    contactName: '',
    contactPhone: '',
    submitting: false,
  },

  onLoad() {
    if (!auth.ensureLogin()) return;
    const user = auth.getUser() || {};
    const isOwner = auth.hasRole('OWNER', user);
    this.setData({
      categories: ['请选择报修分类'].concat(config.repairCategories),
      contactName: user.realName || user.nickname || '',
      contactPhone: user.phone || '',
      blocked: !isOwner,
    });
    if (!isOwner) {
      this.setData({ loadingRooms: false });
      return;
    }
    this.loadRooms();
  },

  async loadRooms() {
    this.setData({ loadingRooms: true, roomsError: false });
    try {
      const res = await request.get('/rooms/mine', null, { silent: true });
      const rooms = Array.isArray(res) ? res : [];
      this.setData({
        rooms: rooms,
        roomOptions: rooms.map(format.roomOption),
        roomIndex: 0,
        loadingRooms: false,
        roomsError: false,
      });
    } catch (err) {
      this.setData({ loadingRooms: false, roomsError: true });
    }
  },

  onRetryRooms() {
    this.loadRooms();
  },

  onRoomChange(e) {
    this.setData({ roomIndex: Number(e.detail.value) || 0 });
  },

  onCategoryChange(e) {
    const index = Number(e.detail.value) || 0;
    this.setData({
      categoryIndex: index,
      category: index > 0 ? this.data.categories[index] : '',
    });
  },

  onUrgencyTap(e) {
    const value = e.currentTarget.dataset.value;
    if (value && value !== this.data.urgency) this.setData({ urgency: value });
  },

  onFieldInput(e) {
    const field = e.currentTarget.dataset.field;
    if (!field) return;
    const value = e.detail.value;
    if (field === 'description') {
      this.setData({ description: value, descLength: value.length });
    } else {
      const patch = {};
      patch[field] = value;
      this.setData(patch);
    }
  },

  validate() {
    const d = this.data;
    if (!d.rooms.length) return '暂无可报修的房屋，请联系物业绑定房屋';
    const room = d.rooms[d.roomIndex];
    if (!room || !room.id) return '请选择报修房屋';
    if (!d.category) return '请选择报修分类';
    const title = d.title.trim();
    if (title.length < 2) return '请填写报修标题（至少 2 个字）';
    if (title.length > 40) return '报修标题最多 40 个字';
    const description = d.description.trim();
    if (description.length < 5) return '请详细描述故障情况（至少 5 个字）';
    if (description.length > 500) return '问题描述最多 500 个字';
    if (!d.contactName.trim()) return '请填写联系人姓名';
    if (d.contactName.trim().length > 20) return '联系人姓名最多 20 个字';
    if (!d.contactPhone.trim()) return '请填写联系电话';
    if (!PHONE_RE.test(d.contactPhone.trim())) return '请填写正确的 11 位手机号';
    return '';
  },

  async onSubmit() {
    if (this.data.submitting || this.data.blocked) return;
    const error = this.validate();
    if (error) {
      wx.showToast({ title: error, icon: 'none', duration: 2200 });
      return;
    }
    const room = this.data.rooms[this.data.roomIndex];
    this.setData({ submitting: true });
    // 在用户手势中调用订阅消息（未配置模板 ID 时静默跳过）
    subscribe.requestSubscribe().catch(function () {});
    try {
      const payload = {
        roomId: room.id,
        category: this.data.category,
        title: this.data.title.trim(),
        description: this.data.description.trim(),
        contactName: this.data.contactName.trim(),
        contactPhone: this.data.contactPhone.trim(),
        urgency: this.data.urgency,
      };
      const created = await request.post('/repairs', payload, { silent: true });
      const id = created && created.id;
      wx.showToast({ title: '报修提交成功', icon: 'success', duration: 1200 });
      setTimeout(function () {
        if (id) {
          wx.redirectTo({
            url: '/pages/repairs/detail?id=' + id,
            fail: function () {
              wx.switchTab({ url: '/pages/repairs/list' });
            },
          });
        } else {
          wx.switchTab({ url: '/pages/repairs/list' });
        }
      }, 500);
    } catch (err) {
      this.setData({ submitting: false });
      wx.showToast({
        title: (err && err.message) || '提交失败，请稍后重试',
        icon: 'none',
        duration: 2600,
      });
    }
  },

  goBack() {
    const pages = getCurrentPages();
    if (pages.length > 1) wx.navigateBack();
    else wx.switchTab({ url: '/pages/repairs/list' });
  },
});
