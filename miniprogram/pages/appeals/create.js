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
    type: 'APPEAL',
    typeOptions: [
      { value: 'APPEAL', label: '便民诉求', desc: '咨询、建议、求助等便民事项' },
      { value: 'COMPLAINT', label: '投诉', desc: '对物业服务或管理问题的投诉' },
    ],
    categories: [],
    categoryIndex: 0,
    category: '',
    title: '',
    content: '',
    contentLen: 0,
    contactPhone: '',
    submitting: false,
  },

  onLoad() {
    if (!auth.ensureLogin()) return;
    const user = auth.getUser() || {};
    const isOwner = auth.hasRole('OWNER', user);
    this.setData({
      categories: ['请选择诉求分类'].concat(config.appealCategories),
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

  onTypeTap(e) {
    const value = e.currentTarget.dataset.value;
    if (value && value !== this.data.type) this.setData({ type: value });
  },

  onCategoryChange(e) {
    const index = Number(e.detail.value) || 0;
    this.setData({
      categoryIndex: index,
      category: index > 0 ? this.data.categories[index] : '',
    });
  },

  onFieldInput(e) {
    const field = e.currentTarget.dataset.field;
    if (!field) return;
    const value = e.detail.value;
    if (field === 'content') {
      this.setData({ content: value, contentLen: value.length });
    } else {
      const patch = {};
      patch[field] = value;
      this.setData(patch);
    }
  },

  validate() {
    const d = this.data;
    if (!d.rooms.length) return '暂无可提交诉求的房屋，请联系物业绑定房屋';
    const room = d.rooms[d.roomIndex];
    if (!room || !room.id) return '请选择关联房屋';
    if (d.type !== 'APPEAL' && d.type !== 'COMPLAINT') return '请选择诉求类型';
    if (!d.category) return '请选择诉求分类';
    const title = d.title.trim();
    if (title.length < 2) return '请填写诉求标题（至少 2 个字）';
    if (title.length > 40) return '诉求标题最多 40 个字';
    const content = d.content.trim();
    if (content.length < 5) return '请详细描述诉求内容（至少 5 个字）';
    if (content.length > 500) return '诉求内容最多 500 个字';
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
    subscribe.requestSubscribe().catch(function () {});
    try {
      const payload = {
        roomId: room.id,
        type: this.data.type,
        category: this.data.category,
        title: this.data.title.trim(),
        content: this.data.content.trim(),
        contactPhone: this.data.contactPhone.trim(),
      };
      const created = await request.post('/appeals', payload, { silent: true });
      const id = created && created.id;
      wx.showToast({ title: '诉求提交成功', icon: 'success', duration: 1200 });
      setTimeout(function () {
        if (id) {
          wx.redirectTo({
            url: '/pages/appeals/detail?id=' + id,
            fail: function () {
              wx.switchTab({ url: '/pages/appeals/list' });
            },
          });
        } else {
          wx.switchTab({ url: '/pages/appeals/list' });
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
    else wx.switchTab({ url: '/pages/appeals/list' });
  },
});
