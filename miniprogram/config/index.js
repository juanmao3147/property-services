/**
 * 小程序运行配置
 * -------------------------------------------------
 * 本地联调：baseUrl 默认指向本机后端 http://127.0.0.1:8080/api。
 * 真机 / 生产：请改成已备案的 HTTPS 域名，并在微信公众平台
 * 「开发管理 → 开发设置 → 服务器域名」配置 request 合法域名。
 */
const config = {
  appName: '邻里家',
  fullName: '小区物业便民服务系统',
  version: '1.0.0',

  /** 接口基础地址（末尾不要带斜杠） */
  baseUrl: 'http://127.0.0.1:8080/api',

  /**
   * true：登录页展示演示身份卡片，使用后端 WECHAT_MOCK_ENABLED=true 的 mock code；
   * false：调用 wx.login() 获取临时 code 走真实微信登录。
   */
  useMockLogin: true,

  /** 请求超时（毫秒）与并发上限（微信限制 10 个并发，留出余量） */
  requestTimeout: 15000,
  maxConcurrentRequests: 8,

  /** 列表默认分页大小 */
  pageSize: 10,

  /** mock 登录 code（对应后端 V2 种子账号） */
  mockCodes: {
    owner: 'demo-owner',
    owner2: 'demo-owner2',
    owner3: 'demo-owner3',
    staff: 'demo-staff',
    admin: 'demo-admin',
  },

  /** 登录页展示的演示身份 */
  demoAccounts: [
    {
      key: 'owner',
      code: 'demo-owner',
      name: '陈晨',
      roleLabel: '业主',
      communityName: '阳光花园小区',
      emoji: '👩',
      tone: 'green',
      desc: '体验报修、缴费与诉求',
    },
    {
      key: 'owner2',
      code: 'demo-owner2',
      name: '林悦',
      roleLabel: '业主',
      communityName: '阳光花园小区',
      emoji: '🌷',
      tone: 'pink',
      desc: '体验业主完整流程',
    },
    {
      key: 'owner3',
      code: 'demo-owner3',
      name: '周舟',
      roleLabel: '业主',
      communityName: '翠湖雅苑',
      emoji: '🧑',
      tone: 'blue',
      desc: '体验跨小区数据隔离',
    },
    {
      key: 'staff',
      code: 'demo-staff',
      name: '张敏',
      roleLabel: '物业工作人员',
      communityName: '阳光花园小区',
      emoji: '🧑‍💼',
      tone: 'teal',
      desc: '体验接单、完工与诉求处理',
    },
    {
      key: 'admin',
      code: 'demo-admin',
      name: '系统管理员',
      roleLabel: '管理员',
      communityName: '全部小区',
      emoji: '🛡️',
      tone: 'amber',
      desc: '体验全域工作台与督办',
    },
  ],

  /** 订阅消息模板 ID；为空时不调用 wx.requestSubscribeMessage（失败静默） */
  subscribeTemplateIds: [],

  /** 报修分类（与种子数据一致，可按业务扩展） */
  repairCategories: ['水电维修', '管道疏通', '电路照明', '门窗锁具', '家电维修', '供暖设施', '公共设施', '其他'],

  /** 诉求分类（docs/API.md 建议值） */
  appealCategories: ['环境卫生', '设施设备', '停车管理', '噪音扰民', '物业服务', '邻里纠纷', '其他'],

  /** 缴费方式（与 docs/API.md 的 payMethod 对齐） */
  payMethods: [
    { value: 'WECHAT', label: '微信支付', emoji: '💚', desc: '推荐使用' },
    { value: 'ALIPAY', label: '支付宝', emoji: '💙', desc: '常用第三方支付' },
    { value: 'BANK', label: '银行卡', emoji: '🏦', desc: '储蓄卡 / 信用卡' },
  ],

  /** tabBar 页面路径（用于消息 link 跳转判断） */
  tabPages: [
    '/pages/home/home',
    '/pages/repairs/list',
    '/pages/appeals/list',
    '/pages/bills/list',
    '/pages/profile/index',
  ],
};

module.exports = config;
