/**
 * 展示格式化与状态映射
 * -------------------------------------------------
 * - 枚举与 docs/API.md 保持一致；后端 xxxLabel 优先，本地映射兜底；
 * - WXML 不能调用方法，所以所有展示字段都在这里预计算（xxxText / xxxTone 等）；
 * - 金额统一用「分」累加，避免浮点误差。
 */

const REPAIR_STATUS = {
  PENDING: { text: '待受理', tone: 'warning' },
  ASSIGNED: { text: '已派工', tone: 'info' },
  PROCESSING: { text: '维修中', tone: 'primary' },
  PENDING_CONFIRM: { text: '待确认', tone: 'warning' },
  REWORK: { text: '返工中', tone: 'danger' },
  CONFIRMED: { text: '已确认', tone: 'success' },
  EVALUATED: { text: '已评价', tone: 'muted' },
};

const APPEAL_STATUS = {
  PENDING: { text: '待受理', tone: 'warning' },
  ACCEPTED: { text: '已受理', tone: 'info' },
  PROCESSING: { text: '处理中', tone: 'primary' },
  REPLIED: { text: '待确认办结', tone: 'warning' },
  COMPLETED: { text: '已办结', tone: 'success' },
};

const BILL_STATUS = {
  UNPAID: { text: '待缴费', tone: 'warning' },
  OVERDUE: { text: '已逾期', tone: 'danger' },
  PAID: { text: '已缴清', tone: 'success' },
};

const URGENCY = {
  NORMAL: { text: '普通', tone: 'muted' },
  URGENT: { text: '紧急', tone: 'danger' },
};

const APPEAL_TYPE = {
  APPEAL: { text: '便民诉求', tone: 'primary' },
  COMPLAINT: { text: '投诉', tone: 'danger' },
};

const ANNOUNCEMENT_CATEGORY = {
  NOTICE: { text: '小区公告', tone: 'primary' },
  RENOVATION: { text: '装修通知', tone: 'warning' },
};

const FEE_TYPE = {
  PROPERTY: { text: '物业费', tone: 'primary' },
  PARKING: { text: '停车费', tone: 'info' },
};

const PAY_METHOD = {
  WECHAT: '微信支付',
  ALIPAY: '支付宝',
  BANK: '银行卡',
};

const ROLE_TEXT = {
  OWNER: '业主',
  STAFF: '物业工作人员',
  ADMIN: '系统管理员',
};

const NOTIFICATION_TYPE = {
  REPAIR: { text: '报修', emoji: '🔧', tone: 'primary' },
  APPEAL: { text: '诉求', emoji: '💬', tone: 'warning' },
  BILL: { text: '账单', emoji: '🧾', tone: 'info' },
  ANNOUNCEMENT: { text: '公告', emoji: '📢', tone: 'success' },
  FUND: { text: '基金', emoji: '🏦', tone: 'success' },
  SYSTEM: { text: '系统', emoji: '🔔', tone: 'muted' },
};

const REPAIR_EVENT_META = {
  SUBMITTED: { title: '提交报修', icon: '📝', tone: 'primary' },
  ACCEPTED: { title: '接单派工', icon: '🧑‍🔧', tone: 'info' },
  STARTED: { title: '开始维修', icon: '🔧', tone: 'primary' },
  COMPLETED: { title: '提交完工', icon: '✅', tone: 'success' },
  CONFIRMED: { title: '确认完成', icon: '👍', tone: 'success' },
  EVALUATED: { title: '服务评价', icon: '⭐', tone: 'success' },
  REJECTED: { title: '申请重办', icon: '↩️', tone: 'danger' },
  REMINDER: { title: '超时提醒', icon: '⏰', tone: 'warning' },
  ESCALATED: { title: '升级督办', icon: '🚨', tone: 'danger' },
  MANUAL_ESCALATED: { title: '人工升级督办', icon: '🚨', tone: 'danger' },
};

const APPEAL_EVENT_META = {
  SUBMITTED: { title: '提交诉求', icon: '📨', tone: 'primary' },
  ACCEPTED: { title: '物业受理', icon: '🙋', tone: 'info' },
  PROCESSING: { title: '开始处理', icon: '🛠️', tone: 'primary' },
  SUPERVISED: { title: '督办提醒', icon: '📣', tone: 'warning' },
  REPLIED: { title: '反馈处理结果', icon: '💬', tone: 'success' },
  COMPLETED: { title: '确认办结', icon: '✅', tone: 'success' },
};

const SCORE_LABELS = ['未评价', '很不满意', '不满意', '一般', '满意', '非常满意'];

/* ============================ 基础工具 ============================ */

function isFiniteNumber(value) {
  return typeof value === 'number' && isFinite(value);
}

function pad2(n) {
  return n < 10 ? '0' + n : String(n);
}

/** 千分位金额，固定 2 位小数：1234.5 → "1,234.50" */
function money(value) {
  const n = Number(value);
  if (!isFinite(n)) return '0.00';
  const negative = n < 0;
  const parts = Math.abs(n).toFixed(2).split('.');
  parts[0] = parts[0].replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return (negative ? '-' : '') + parts.join('.');
}

/** 按分累加，返回元（数字） */
function sumAmount(items, field) {
  let cents = 0;
  (items || []).forEach(function (item) {
    const value = field ? item && item[field] : item;
    const n = Number(value);
    if (isFinite(n)) cents += Math.round(n * 100);
  });
  return cents / 100;
}

function formatDateTime(value) {
  if (!value) return '';
  const text = String(value).replace('T', ' ');
  if (text.length >= 16) return text.slice(0, 16);
  return text;
}

function formatDate(value) {
  if (!value) return '';
  return String(value).slice(0, 10);
}

/** 列表用短时间：当年 "MM-DD HH:mm"，跨年 "YYYY-MM-DD HH:mm" */
function formatShortTime(value) {
  if (!value) return '';
  const text = String(value).replace('T', ' ');
  const match = text.match(/^(\d{4})-(\d{2})-(\d{2})[ ](\d{2}):(\d{2})/);
  if (!match) return text.slice(0, 16);
  const currentYear = new Date().getFullYear();
  const yearPart = Number(match[1]) === currentYear ? '' : match[1] + '-';
  return yearPart + match[2] + '-' + match[3] + ' ' + match[4] + ':' + match[5];
}

/** 列表用短日期：当年 "MM-DD"，跨年 "YYYY-MM-DD" */
function shortDate(value) {
  if (!value) return '';
  const text = String(value);
  const match = text.match(/^(\d{4})-(\d{2})-(\d{2})/);
  if (!match) return text.slice(0, 10);
  const currentYear = new Date().getFullYear();
  return Number(match[1]) === currentYear ? match[2] + '-' + match[3] : match[1] + '-' + match[2] + '-' + match[3];
}

function parseDateTime(value) {
  const match = String(value || '').match(
    /^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::(\d{2}))?)?/
  );
  if (!match) return null;
  return new Date(
    Number(match[1]),
    Number(match[2]) - 1,
    Number(match[3]),
    Number(match[4] || 0),
    Number(match[5] || 0),
    Number(match[6] || 0)
  );
}

/** 通知列表：刚刚 / x 分钟前 / x 小时前 / x 天前 / 具体时间 */
function formatRelativeTime(value) {
  const date = parseDateTime(value);
  if (!date) return formatShortTime(value);
  const diff = Date.now() - date.getTime();
  if (diff < 0) return formatShortTime(value);
  const minutes = Math.floor(diff / 60000);
  if (minutes < 1) return '刚刚';
  if (minutes < 60) return minutes + ' 分钟前';
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return hours + ' 小时前';
  const days = Math.floor(hours / 24);
  if (days < 7) return days + ' 天前';
  return formatShortTime(value);
}

function truncate(text, max) {
  const value = String(text || '');
  if (value.length <= max) return value;
  return value.slice(0, max) + '…';
}

function stripNewlines(text) {
  return String(text || '').replace(/\s+/g, ' ').trim();
}

function joinText(parts, separator) {
  return parts.filter(function (part) {
    return part !== undefined && part !== null && part !== '';
  }).join(separator === undefined ? ' ' : separator);
}

/** PageResult 是否有下一页（兼容 pages 缺省） */
function hasMore(res, page, size) {
  if (!res) return false;
  if (typeof res.pages === 'number' && isFinite(res.pages)) return page < res.pages;
  if (typeof res.total === 'number' && isFinite(res.total)) return page * size < res.total;
  return (res.list || []).length >= size;
}

function scoreLabel(score) {
  const n = Number(score) || 0;
  return SCORE_LABELS[n] || SCORE_LABELS[0];
}

function scoreStars(score) {
  const n = Math.max(0, Math.min(5, Number(score) || 0));
  let text = '';
  for (let i = 0; i < 5; i += 1) text += i < n ? '★' : '☆';
  return text;
}

/** 评价星级的可遍历数组 [{ key, on }]（WXML 中用 item.on 切换样式） */
function starsFor(score) {
  const n = Math.max(0, Math.min(5, Number(score) || 0));
  const list = [];
  for (let i = 1; i <= 5; i += 1) list.push({ key: i, on: i <= n });
  return list;
}

function roomOption(room) {
  let text = joinText([room.communityName, room.buildingName, room.roomNo], ' ');
  if (room.area !== undefined && room.area !== null && room.area !== '') {
    text += '（' + Number(room.area) + '㎡）';
  }
  return text;
}

/* ============================ 报修 ============================ */

function decorateRepair(item) {
  if (!item) return null;
  const status = REPAIR_STATUS[item.status] || {
    text: item.statusLabel || item.status || '未知状态',
    tone: 'muted',
  };
  const urgency = URGENCY[item.urgency] || {
    text: item.urgencyLabel || item.urgency || '普通',
    tone: 'muted',
  };
  const score = Number(item.evaluationScore) || 0;
  return Object.assign({}, item, {
    statusText: item.statusLabel || status.text,
    statusTone: status.tone,
    urgencyText: item.urgencyLabel || urgency.text,
    urgencyTone: urgency.tone,
    roomText: joinText([item.communityName, item.buildingName, item.roomNo], ' '),
    createdText: formatShortTime(item.createdAt),
    createdFullText: formatDateTime(item.createdAt),
    assignedAtText: formatDateTime(item.assignedAt),
    acceptedAtText: formatDateTime(item.acceptedAt),
    startedAtText: formatDateTime(item.startedAt),
    completedAtText: formatDateTime(item.completedAt),
    confirmedAtText: formatDateTime(item.confirmedAt),
    evaluatedAtText: formatDateTime(item.evaluatedAt),
    escalatedAtText: formatDateTime(item.escalatedAt),
    acceptDeadlineText: formatDateTime(item.acceptDeadline),
    processDeadlineText: formatDateTime(item.processDeadline),
    evaluationScore: score,
    hasEvaluation: score > 0,
    evaluationStars: starsFor(score),
    starText: score > 0 ? scoreStars(score) : '',
    scoreText: score > 0 ? score + ' 分 · ' + scoreLabel(score) : '',
    isOverdue: !!item.overdue,
    isEscalated: !!item.escalated,
    isActive: item.status !== 'EVALUATED',
    reworkLabel: Number(item.reworkCount) > 0 ? '返工 ' + item.reworkCount + ' 次' : '',
    timeline: buildRepairTimeline(item.events || []),
  });
}

function repairTip(status, staff) {
  const tips = {
    PENDING: staff ? '请尽快接单派工，避免超时提醒' : '报修已提交，等待物业受理',
    ASSIGNED: staff ? '已接单派工，请安排维修人员开始维修' : '物业已接单，等待维修人员上门',
    PROCESSING: staff ? '维修进行中，完成后请提交维修结果' : '维修进行中，请保持电话畅通',
    PENDING_CONFIRM: staff ? '已提交完工，等待业主确认' : '维修已完成，请确认处理结果',
    REWORK: staff ? '业主申请重办，请重新开始维修' : '已申请重办，物业将重新安排处理',
    CONFIRMED: staff ? '业主已确认完成，等待服务评价' : '已确认完成，请为本次服务评价',
    EVALUATED: staff ? '工单已评价闭环' : '感谢您的评价，工单已闭环完成',
  };
  return tips[status] || '';
}

function repairBarMode(status, isOwner, isStaff) {
  if (isStaff) {
    if (status === 'PENDING') return 'staff-accept';
    if (status === 'ASSIGNED' || status === 'REWORK') return 'staff-start';
    if (status === 'PROCESSING') return 'staff-complete';
    return '';
  }
  if (isOwner && status === 'PENDING_CONFIRM') return 'owner-confirm';
  return '';
}

/* ============================ 诉求 ============================ */

function decorateAppeal(item) {
  if (!item) return null;
  const status = APPEAL_STATUS[item.status] || {
    text: item.statusLabel || item.status || '未知状态',
    tone: 'muted',
  };
  const type = APPEAL_TYPE[item.type] || {
    text: item.typeLabel || item.type || '诉求',
    tone: 'primary',
  };
  const superviseCount = Number(item.superviseCount) || 0;
  return Object.assign({}, item, {
    statusText: item.statusLabel || status.text,
    statusTone: status.tone,
    typeText: item.typeLabel || type.text,
    typeTone: type.tone,
    roomText: joinText([item.communityName, item.buildingName, item.roomNo], ' '),
    createdText: formatShortTime(item.createdAt),
    createdFullText: formatDateTime(item.createdAt),
    repliedAtText: formatDateTime(item.repliedAt),
    completedAtText: formatDateTime(item.completedAt),
    lastSupervisedAtText: formatDateTime(item.lastSupervisedAt),
    superviseCount: superviseCount,
    superviseLabel: superviseCount > 0 ? '督办 ' + superviseCount + ' 次' : '',
    isActive: item.status !== 'COMPLETED',
    timeline: buildAppealTimeline(item.events || []),
    supervisions: Array.isArray(item.supervisions)
      ? item.supervisions.map(decorateSupervision)
      : [],
  });
}

function decorateSupervision(item) {
  if (!item) return null;
  return Object.assign({}, item, {
    roleText: ROLE_TEXT[item.userRole] || item.userRole || '',
    createdText: formatDateTime(item.createdAt),
  });
}

function appealTip(status, staff) {
  const tips = {
    PENDING: staff ? '请尽快受理业主诉求' : '诉求已提交，等待物业受理',
    ACCEPTED: staff ? '已受理，请开始处理' : '物业已受理，正在安排处理',
    PROCESSING: staff ? '处理中，完成后请反馈处理结果' : '物业正在处理中，请耐心等待',
    REPLIED: staff ? '已反馈处理结果，等待业主确认办结' : '物业已反馈处理结果，请确认是否办结',
    COMPLETED: staff ? '诉求已办结闭环' : '诉求已办结，感谢您的反馈',
  };
  return tips[status] || '';
}

/* ============================ 账单 ============================ */

function decoratePayment(payment) {
  if (!payment) return null;
  return Object.assign({}, payment, {
    payMethodText: payment.payMethodLabel || PAY_METHOD[payment.payMethod] || payment.payMethod || '—',
    statusText: payment.status === 'SUCCESS' ? '支付成功' : payment.status || '—',
    amountText: money(payment.amount),
    paidAtText: formatDateTime(payment.paidAt),
    createdText: formatDateTime(payment.createdAt),
  });
}

function decorateBill(item) {
  if (!item) return null;
  const status = BILL_STATUS[item.status] || {
    text: item.statusLabel || item.status || '未知状态',
    tone: 'muted',
  };
  const fee = FEE_TYPE[item.feeType] || {
    text: item.feeTypeLabel || item.feeType || '费用',
    tone: 'primary',
  };
  const isProperty = item.feeType === 'PROPERTY';
  return Object.assign({}, item, {
    statusText: item.statusLabel || status.text,
    statusTone: status.tone,
    feeTypeText: item.feeTypeLabel || fee.text,
    feeTypeTone: fee.tone,
    isProperty: isProperty,
    targetLabel: isProperty ? '房屋' : '车位',
    targetText: isProperty
      ? joinText([item.buildingName, item.roomNo], ' ')
      : joinText([item.spaceNo], ' '),
    plateText: item.plateNumber || '',
    roomText: joinText([item.communityName, item.buildingName, item.roomNo], ' '),
    amountText: money(item.amount),
    periodText: item.period ? item.period + ' 账期' : '',
    dueDateText: formatDate(item.dueDate),
    paidAtText: formatDateTime(item.paidAt),
    generatedAtText: formatDateTime(item.generatedAt),
    createdText: formatShortTime(item.createdAt),
    createdFullText: formatDateTime(item.createdAt),
    payment: decoratePayment(item.payment),
    canPay: item.status === 'UNPAID' || item.status === 'OVERDUE',
    isPaid: item.status === 'PAID',
    isOverdue: item.status === 'OVERDUE',
  });
}

function billTip(status, staff) {
  const tips = {
    UNPAID: staff ? '该账单尚未缴纳，可代业主登记缴费' : '请于到期日前完成缴费，避免产生逾期',
    OVERDUE: staff ? '该账单已逾期，请提醒业主尽快缴纳或代登记缴费' : '账单已逾期，请尽快补缴，以免影响服务',
    PAID: staff ? '该账单已缴清，无需重复登记' : '账单已缴清，感谢您的配合',
  };
  return tips[status] || '';
}

/* ============================ 公告 / 通知 ============================ */

function decorateAnnouncement(item) {
  if (!item) return null;
  const category = ANNOUNCEMENT_CATEGORY[item.category] || {
    text: item.categoryLabel || item.category || '公告',
    tone: 'muted',
  };
  const isDraft = item.status === 'DRAFT';
  const publishTime = item.publishedAt || item.createdAt;
  return Object.assign({}, item, {
    categoryText: item.categoryLabel || category.text,
    categoryTone: category.tone,
    statusText: isDraft ? '草稿' : '已发布',
    statusTone: isDraft ? 'muted' : 'success',
    isDraft: isDraft,
    isPinned: !!item.isPinned,
    publishedAtText: formatDateTime(publishTime),
    dateText: formatDate(publishTime),
    shortDate: shortDate(publishTime),
    createdText: formatDateTime(item.createdAt),
    viewCount: Number(item.viewCount) || 0,
    summary: truncate(stripNewlines(item.content || ''), 64),
    content: item.content || '',
  });
}

function decorateNotification(item) {
  if (!item) return null;
  const meta = NOTIFICATION_TYPE[item.type] || {
    text: item.type || '消息',
    emoji: '🔔',
    tone: 'muted',
  };
  return Object.assign({}, item, {
    typeText: meta.text,
    typeEmoji: meta.emoji,
    typeTone: meta.tone,
    isRead: !!item.isRead,
    createdText: formatRelativeTime(item.createdAt),
    createdFullText: formatDateTime(item.createdAt),
  });
}

/* ============================ 时间线 ============================ */

function buildTimeline(events, meta) {
  const list = Array.isArray(events) ? events.slice() : [];
  list.sort(function (a, b) {
    const ta = String(a.createdAt || '');
    const tb = String(b.createdAt || '');
    if (ta === tb) return (Number(a.id) || 0) - (Number(b.id) || 0);
    return ta < tb ? -1 : 1;
  });
  return list.map(function (event, index) {
    const eventMeta = meta[event.eventType] || { title: '动态更新', icon: '•', tone: 'muted' };
    return {
      key: event.id !== undefined && event.id !== null ? 'evt-' + event.id : 'evt-' + index,
      eventType: event.eventType,
      title: eventMeta.title,
      description: event.description || '',
      timeText: formatShortTime(event.createdAt),
      timeFull: formatDateTime(event.createdAt),
      operatorText: joinText([event.operatorName, ROLE_TEXT[event.operatorRole] || ''], ' · '),
      tone: eventMeta.tone,
      icon: eventMeta.icon,
    };
  });
}

function buildRepairTimeline(events) {
  return buildTimeline(events, REPAIR_EVENT_META);
}

function buildAppealTimeline(events) {
  return buildTimeline(events, APPEAL_EVENT_META);
}

module.exports = {
  REPAIR_STATUS: REPAIR_STATUS,
  APPEAL_STATUS: APPEAL_STATUS,
  BILL_STATUS: BILL_STATUS,
  URGENCY: URGENCY,
  APPEAL_TYPE: APPEAL_TYPE,
  ANNOUNCEMENT_CATEGORY: ANNOUNCEMENT_CATEGORY,
  FEE_TYPE: FEE_TYPE,
  PAY_METHOD: PAY_METHOD,
  SCORE_LABELS: SCORE_LABELS,
  money: money,
  sumAmount: sumAmount,
  formatDateTime: formatDateTime,
  formatDate: formatDate,
  formatShortTime: formatShortTime,
  shortDate: shortDate,
  formatRelativeTime: formatRelativeTime,
  truncate: truncate,
  stripNewlines: stripNewlines,
  joinText: joinText,
  hasMore: hasMore,
  scoreLabel: scoreLabel,
  scoreStars: scoreStars,
  starsFor: starsFor,
  roomOption: roomOption,
  decorateRepair: decorateRepair,
  decorateAppeal: decorateAppeal,
  decorateSupervision: decorateSupervision,
  decorateBill: decorateBill,
  decoratePayment: decoratePayment,
  decorateAnnouncement: decorateAnnouncement,
  decorateNotification: decorateNotification,
  buildRepairTimeline: buildRepairTimeline,
  buildAppealTimeline: buildAppealTimeline,
  repairTip: repairTip,
  appealTip: appealTip,
  repairBarMode: repairBarMode,
  billTip: billTip,
};
