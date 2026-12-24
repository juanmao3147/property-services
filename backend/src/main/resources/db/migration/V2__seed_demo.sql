-- ============================================================
-- 演示种子数据（日期相对当前日期生成，保证演示始终“当季”）
-- 所有演示账号密码：Prop@123（BCrypt，上线前请修改）
-- ============================================================
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;
SET @now = NOW();
SET @today = CURDATE();
SET @pwd = '$2a$10$vSD9W43hf0p8Mpwp7fFD2.Y8z2oVM3/hKjyLpE.5MPnr6Zc7vaC0.';

-- ---------- 角色 ----------
INSERT INTO roles (id, code, name, description) VALUES
(1, 'ADMIN', '系统管理员', '拥有系统全部管理权限，负责用户角色、审计与全局配置'),
(2, 'STAFF', '物业工作人员', '负责公告、工单、诉求、账单、大修基金等日常物业业务'),
(3, 'OWNER', '小区业主', '使用微信小程序报修、诉求、缴费、查看公示与消息');

-- ---------- 小区 ----------
INSERT INTO communities (id, code, name, address, property_company, contact_phone) VALUES
(1, 'SUNSHINE', '阳光花园小区', '上海市浦东新区锦绣路88号', '宜居物业服务有限公司', '021-55500001'),
(2, 'LAKEVIEW', '翠湖雅苑', '杭州市西湖区文三路168号', '湖畔物业服务有限公司', '0571-55500002');

-- ---------- 用户 ----------
INSERT INTO users (id, username, password_hash, nickname, real_name, phone, email, openid, community_id, status) VALUES
(1, 'admin', @pwd, '管理员', '系统管理员', '13800000000', 'admin@demo.local', 'mock-admin', NULL, 1),
(2, 'staff1', @pwd, '张管家', '张敏', '13800000001', 'staff1@demo.local', 'mock-staff', 1, 1),
(3, 'staff2', @pwd, '李管家', '李强', '13800000002', 'staff2@demo.local', 'mock-staff2', 2, 1),
(4, 'owner1', @pwd, '晨晨', '陈晨', '13800000011', 'owner1@demo.local', 'mock-owner', 1, 1),
(5, 'owner2', @pwd, '悦悦', '林悦', '13800000012', 'owner2@demo.local', 'mock-owner2', 1, 1),
(6, 'owner3', @pwd, '舟舟', '周舟', '13800000013', 'owner3@demo.local', 'mock-owner3', 2, 1);

-- 多角色示例：admin 同时具备 ADMIN 与 STAFF 角色
INSERT INTO user_roles (user_id, role_id) VALUES
(1, 1), (1, 2),
(2, 2), (3, 2),
(4, 3), (5, 3), (6, 3);

-- ---------- 楼栋 ----------
INSERT INTO buildings (id, community_id, code, name, floors, total_units) VALUES
(1, 1, 'B1', '1号楼', 18, 72),
(2, 1, 'B2', '2号楼', 18, 72),
(3, 1, 'B3', '3号楼', 11, 44),
(4, 2, 'C1', '1号楼', 20, 80),
(5, 2, 'C2', '2号楼', 16, 64);

-- ---------- 房屋 ----------
INSERT INTO rooms (id, community_id, building_id, room_no, area, owner_user_id, occupancy_status) VALUES
(1, 1, 1, '1-101', 89.50, 4, 'OCCUPIED'),
(2, 1, 1, '1-102', 112.00, 5, 'OCCUPIED'),
(3, 1, 1, '1-201', 89.50, NULL, 'VACANT'),
(4, 1, 1, '1-202', 112.00, 4, 'OCCUPIED'),
(5, 1, 2, '2-101', 96.00, 5, 'OCCUPIED'),
(6, 1, 2, '2-102', 128.00, 4, 'OCCUPIED'),
(7, 1, 3, '3-101', 78.00, NULL, 'RENOVATING'),
(8, 2, 4, '1-101', 98.00, 6, 'OCCUPIED'),
(9, 2, 4, '1-102', 118.00, 6, 'OCCUPIED'),
(10, 2, 5, '2-101', 105.00, NULL, 'VACANT');

-- ---------- 收费标准 ----------
INSERT INTO fee_standards (id, community_id, fee_type, name, unit_price, unit, effective_date, status) VALUES
(1, 1, 'PROPERTY', '物业服务费', 2.80, '元/㎡·月', DATE_SUB(@today, INTERVAL 180 DAY), 'ACTIVE'),
(2, 1, 'PARKING', '地下车位管理费', 150.00, '元/位·月', DATE_SUB(@today, INTERVAL 180 DAY), 'ACTIVE'),
(3, 2, 'PROPERTY', '物业服务费', 3.20, '元/㎡·月', DATE_SUB(@today, INTERVAL 180 DAY), 'ACTIVE'),
(4, 2, 'PARKING', '地下车位管理费', 180.00, '元/位·月', DATE_SUB(@today, INTERVAL 180 DAY), 'ACTIVE');

-- ---------- 停车位 ----------
INSERT INTO parking_spaces (id, community_id, building_id, space_no, owner_user_id, plate_number, status) VALUES
(1, 1, 1, 'B1-001', 4, '沪A·D12345', 'ACTIVE'),
(2, 1, 2, 'B2-018', 5, '沪B·E67890', 'ACTIVE'),
(3, 2, 4, 'A-021', 6, '浙A·F88888', 'ACTIVE');

-- ---------- 公告 ----------
INSERT INTO announcements (id, community_id, category, title, content, is_pinned, status, published_at, publisher_id, view_count, created_at) VALUES
(1, 1, 'NOTICE', '关于冬季供暖设备检修的通知',
 '尊敬的各位业主：\n\n为保障今冬供暖系统安全稳定运行，物业将于本周六 09:00—17:00 对小区换热站及公共管网进行例行检修。检修期间部分楼栋可能出现短时水温波动，请提前做好安排。\n\n如遇紧急情况，请致电物业服务中心 021-55500001。感谢您的理解与配合！\n\n阳光花园物业服务中心',
 1, 'PUBLISHED', DATE_SUB(@now, INTERVAL 2 DAY), 2, 86, DATE_SUB(@now, INTERVAL 2 DAY)),
(2, 1, 'RENOVATION', '3号楼装修施工温馨提示',
 '3号楼 3-101 室将于本周三起进行室内装修，预计工期 45 天。施工时间为工作日 08:30—12:00、14:00—18:00，周末及法定节假日禁止产生噪音的作业。\n\n物业已要求施工方做好楼道保护、建筑垃圾袋装清运及粉尘控制。请相邻住户关好门窗，如有影响请及时联系物业管家。',
 0, 'PUBLISHED', DATE_SUB(@now, INTERVAL 1 DAY), 2, 32, DATE_SUB(@now, INTERVAL 1 DAY)),
(3, 2, 'NOTICE', '翠湖雅苑12月物业服务月报',
 '十二月物业服务月报已发布：本月完成电梯维保 8 次、消防巡检 4 次、公共照明维修 12 处；受理报修 24 单，按期办结率 95.8%。\n\n下月计划开展地下车库冲洗及冬季绿化防冻养护，欢迎业主监督并提出宝贵建议。',
 0, 'PUBLISHED', DATE_SUB(@now, INTERVAL 3 DAY), 3, 45, DATE_SUB(@now, INTERVAL 3 DAY)),
(4, 2, 'RENOVATION', '关于规范住宅装修时间的通知',
 '为营造安静、和谐的居住环境，请各装修户严格遵守《住宅室内装饰装修管理办法》及小区管理规约：每日 12:00—14:00、18:00—次日 08:30 不得进行产生噪音的装修作业；建筑垃圾须袋装后投放至指定堆放点。\n\n物业将加强巡查，对违规行为予以劝阻并记录。',
 0, 'PUBLISHED', DATE_SUB(@now, INTERVAL 5 DAY), 3, 27, DATE_SUB(@now, INTERVAL 5 DAY)),
(5, 1, 'NOTICE', '元旦假期安全温馨提示',
 '元旦假期将至，请各位业主外出前关好门窗、水电气阀门，妥善保管贵重物品；请勿在楼道堆放杂物，保持消防通道畅通。物业服务中心假期 24 小时值班。',
 0, 'DRAFT', NULL, 2, 0, DATE_SUB(@now, INTERVAL 3 HOUR)),
(6, 2, 'NOTICE', '电梯年检停运公告',
 '根据特种设备年检安排，2号楼 2 号客梯将于明日上午 09:00—11:30 停运年检。期间请使用 1 号客梯或步行楼梯，给您带来不便敬请谅解。',
 0, 'PUBLISHED', DATE_SUB(@now, INTERVAL 6 HOUR), 3, 12, DATE_SUB(@now, INTERVAL 6 HOUR)),
(7, 1, 'NOTICE', '12月物业费账单已生成，请及时缴纳',
 '本年度 12 月物业服务费及车位管理费账单已生成，请各位业主通过微信小程序“费用中心”查看明细并完成缴费。如对账单有疑问，请联系物业服务中心核实。',
 1, 'PUBLISHED', DATE_SUB(@now, INTERVAL 20 HOUR), 2, 64, DATE_SUB(@now, INTERVAL 20 HOUR));

-- ---------- 报修工单 ----------
INSERT INTO repair_orders
(id, order_no, community_id, building_id, room_id, owner_user_id, category, title, description, contact_name, contact_phone,
 urgency, status, images, acceptor_id, acceptor_name, worker_name, assigned_at, accepted_at, started_at, completed_at,
 repair_result, complete_images, confirmed_at, evaluation_score, evaluation_comment, evaluated_at, rework_count, rework_reason,
 accept_deadline, process_deadline, reminder_count, escalated, escalated_at, escalation_level, created_at, updated_at)
VALUES
(1, CONCAT('RP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 8 DAY), '%Y%m%d'), '-0001'), 1, 1, 1, 4, '水电维修', '厨房水龙头漏水',
 '厨房洗菜盆下方水龙头接口持续滴水，已用毛巾临时接水，麻烦尽快上门检查。', '陈晨', '13800000011', 'NORMAL', 'EVALUATED', '[]',
 2, '张敏', '张敏', DATE_ADD(DATE_SUB(@now, INTERVAL 8 DAY), INTERVAL 20 MINUTE), DATE_ADD(DATE_SUB(@now, INTERVAL 8 DAY), INTERVAL 30 MINUTE),
 DATE_ADD(DATE_SUB(@now, INTERVAL 8 DAY), INTERVAL 1 HOUR), DATE_SUB(@now, INTERVAL 7 DAY),
 '已更换水龙头阀芯并重新缠绕生料带，试水 10 分钟无渗漏。', '[]', DATE_SUB(@now, INTERVAL 6 DAY), 5, '师傅上门很及时，维修专业，收费透明。',
 DATE_ADD(DATE_SUB(@now, INTERVAL 6 DAY), INTERVAL 2 HOUR), 0, NULL,
 DATE_ADD(DATE_SUB(@now, INTERVAL 8 DAY), INTERVAL 2 HOUR), DATE_ADD(DATE_SUB(@now, INTERVAL 8 DAY), INTERVAL 12 HOUR),
 0, 0, NULL, 0, DATE_SUB(@now, INTERVAL 8 DAY), DATE_ADD(DATE_SUB(@now, INTERVAL 6 DAY), INTERVAL 2 HOUR)),
(2, CONCAT('RP', DATE_FORMAT(@today, '%Y%m%d'), '-0002'), 1, 1, 2, 5, '管道疏通', '卫生间下水道堵塞',
 '卫生间地漏排水缓慢，目前积水已漫到门口，影响正常使用，请尽快处理。', '林悦', '13800000012', 'URGENT', 'PENDING', '[]',
 NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0, NULL,
 DATE_SUB(@now, INTERVAL 3 HOUR), NULL, 0, 0, NULL, 0, DATE_SUB(@now, INTERVAL 5 HOUR), DATE_SUB(@now, INTERVAL 5 HOUR)),
(3, CONCAT('RP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 1 DAY), '%Y%m%d'), '-0003'), 1, 1, 4, 4, '电路照明', '客厅照明线路故障',
 '客厅主灯与两路射灯同时不亮，插座正常，怀疑照明回路跳闸或接触不良。', '陈晨', '13800000011', 'NORMAL', 'PROCESSING', '[]',
 2, '张敏', '张敏', DATE_SUB(@now, INTERVAL 24 HOUR), DATE_SUB(@now, INTERVAL 24 HOUR), DATE_SUB(@now, INTERVAL 20 HOUR), NULL,
 NULL, NULL, NULL, NULL, NULL, NULL, 0, NULL,
 DATE_ADD(DATE_SUB(@now, INTERVAL 26 HOUR), INTERVAL 2 HOUR), DATE_ADD(@now, INTERVAL 8 HOUR), 0, 0, NULL, 0,
 DATE_SUB(@now, INTERVAL 26 HOUR), DATE_SUB(@now, INTERVAL 20 HOUR)),
(4, CONCAT('RP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 2 DAY), '%Y%m%d'), '-0004'), 1, 2, 5, 5, '门窗锁具', '入户门锁损坏',
 '入户门锁芯卡死，钥匙无法正常转动，目前只能从阳台侧门进出，希望今天安排维修。', '林悦', '13800000012', 'URGENT', 'PENDING_CONFIRM', '[]',
 2, '张敏', '张敏', DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 10 MINUTE), DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 15 MINUTE),
 DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 1 HOUR), DATE_SUB(@now, INTERVAL 3 HOUR),
 '已更换 C 级锁芯并完成调试，门锁恢复正常使用，同时为业主配齐 3 把钥匙。', '[]', NULL, NULL, NULL, NULL, 0, NULL,
 DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 2 HOUR), DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 13 HOUR),
 0, 0, NULL, 0, DATE_SUB(@now, INTERVAL 2 DAY), DATE_SUB(@now, INTERVAL 3 HOUR)),
(5, CONCAT('RP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 5 DAY), '%Y%m%d'), '-0005'), 2, 4, 8, 6, '门窗维修', '阳台窗户渗水',
 '下雨后阳台窗框下沿持续渗水，墙面已出现水渍，请尽快上门检查密封情况。', '周舟', '13800000013', 'NORMAL', 'REWORK', '[]',
 3, '李强', '李强', DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 20 MINUTE), DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 30 MINUTE),
 DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 1 HOUR), DATE_SUB(@now, INTERVAL 3 DAY),
 '已更换窗框密封条并打胶处理，待观察。', '[]', NULL, NULL, NULL, NULL, 1, '雨后仍有渗水，请重新检查窗框密封胶。',
 DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 2 HOUR), DATE_ADD(@now, INTERVAL 10 HOUR), 0, 0, NULL, 0,
 DATE_SUB(@now, INTERVAL 5 DAY), DATE_SUB(@now, INTERVAL 2 DAY)),
(6, CONCAT('RP', DATE_FORMAT(@today, '%Y%m%d'), '-0006'), 2, 4, 9, 6, '供暖设施', '暖气片不热',
 '客厅和次卧暖气片进水口有温度，但整组暖气片始终不热，请安排师傅检查排气或阀门。', '周舟', '13800000013', 'NORMAL', 'PENDING', '[]',
 NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0, NULL,
 DATE_ADD(@now, INTERVAL 100 MINUTE), NULL, 0, 0, NULL, 0, DATE_SUB(@now, INTERVAL 20 MINUTE), DATE_SUB(@now, INTERVAL 20 MINUTE)),
(7, CONCAT('RP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 4 DAY), '%Y%m%d'), '-0007'), 1, 2, 6, 4, '家电维修', '空调外机异响',
 '空调开启制热后外机持续发出金属碰撞声，夜间比较明显，请安排检查支架和风扇。', '陈晨', '13800000011', 'NORMAL', 'CONFIRMED', '[]',
 2, '张敏', '张敏', DATE_ADD(DATE_SUB(@now, INTERVAL 4 DAY), INTERVAL 10 MINUTE), DATE_ADD(DATE_SUB(@now, INTERVAL 4 DAY), INTERVAL 15 MINUTE),
 DATE_ADD(DATE_SUB(@now, INTERVAL 4 DAY), INTERVAL 1 HOUR), DATE_SUB(@now, INTERVAL 1 DAY),
 '已加固外机支架并补充减震垫，试机 20 分钟无异响。', '[]', DATE_SUB(@now, INTERVAL 10 HOUR), NULL, NULL, NULL, 0, NULL,
 DATE_ADD(DATE_SUB(@now, INTERVAL 4 DAY), INTERVAL 2 HOUR), DATE_ADD(DATE_SUB(@now, INTERVAL 4 DAY), INTERVAL 12 HOUR),
 0, 0, NULL, 0, DATE_SUB(@now, INTERVAL 4 DAY), DATE_SUB(@now, INTERVAL 10 HOUR)),
(8, CONCAT('RP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 10 DAY), '%Y%m%d'), '-0008'), 1, 1, 2, 5, '公共设施', '楼道感应灯不亮',
 '1号楼 10 层电梯厅的感应灯白天正常，夜间不亮，晚上出入看不清，请检查感应开关。', '林悦', '13800000012', 'NORMAL', 'EVALUATED', '[]',
 2, '张敏', '张敏', DATE_ADD(DATE_SUB(@now, INTERVAL 10 DAY), INTERVAL 8 MINUTE), DATE_ADD(DATE_SUB(@now, INTERVAL 10 DAY), INTERVAL 10 MINUTE),
 DATE_ADD(DATE_SUB(@now, INTERVAL 10 DAY), INTERVAL 40 MINUTE), DATE_SUB(@now, INTERVAL 9 DAY),
 '已更换楼道感应开关及 LED 灯泡，夜间多次测试正常。', '[]', DATE_ADD(DATE_SUB(@now, INTERVAL 9 DAY), INTERVAL 2 HOUR), 4,
 '处理较快，但希望后续多巡查公共照明。', DATE_SUB(@now, INTERVAL 8 DAY), 0, NULL,
 DATE_ADD(DATE_SUB(@now, INTERVAL 10 DAY), INTERVAL 2 HOUR), DATE_ADD(DATE_SUB(@now, INTERVAL 10 DAY), INTERVAL 12 HOUR),
 0, 0, NULL, 0, DATE_SUB(@now, INTERVAL 10 DAY), DATE_SUB(@now, INTERVAL 8 DAY)),
(9, CONCAT('RP', DATE_FORMAT(@today, '%Y%m%d'), '-0009'), 2, 4, 9, 6, '水电维修', '厨房插座跳闸',
 '厨房两个五孔插座同时没电，配电箱内对应空开一推就跳，请检查是否线路短路。', '周舟', '13800000013', 'NORMAL', 'ASSIGNED', '[]',
 3, '李强', '李强', DATE_SUB(@now, INTERVAL 10 MINUTE), DATE_SUB(@now, INTERVAL 10 MINUTE), NULL, NULL,
 NULL, NULL, NULL, NULL, NULL, NULL, 0, NULL,
 DATE_ADD(DATE_SUB(@now, INTERVAL 40 MINUTE), INTERVAL 2 HOUR), DATE_ADD(@now, INTERVAL 11 HOUR), 0, 0, NULL, 0,
 DATE_SUB(@now, INTERVAL 40 MINUTE), DATE_SUB(@now, INTERVAL 10 MINUTE));

-- 报修流转轨迹
INSERT INTO repair_events (repair_id, event_type, description, operator_id, operator_name, operator_role, created_at) VALUES
(1, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 8 DAY)),
(1, 'ACCEPTED', '物业已接单并派工，维修人员：张敏。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 8 DAY), INTERVAL 30 MINUTE)),
(1, 'STARTED', '维修人员已到达现场，开始处理。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 8 DAY), INTERVAL 1 HOUR)),
(1, 'COMPLETED', '维修完成：已更换水龙头阀芯并重新缠绕生料带，试水 10 分钟无渗漏。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 7 DAY)),
(1, 'CONFIRMED', '业主确认维修结果。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 6 DAY)),
(1, 'EVALUATED', '业主完成服务评价：5 星，师傅上门很及时，维修专业，收费透明。', 4, '陈晨', 'OWNER', DATE_ADD(DATE_SUB(@now, INTERVAL 6 DAY), INTERVAL 2 HOUR)),
(2, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 5, '林悦', 'OWNER', DATE_SUB(@now, INTERVAL 5 HOUR)),
(3, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 26 HOUR)),
(3, 'ACCEPTED', '物业已接单并派工，维修人员：张敏。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 24 HOUR)),
(3, 'STARTED', '维修人员已到达现场，开始处理。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 20 HOUR)),
(4, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 5, '林悦', 'OWNER', DATE_SUB(@now, INTERVAL 2 DAY)),
(4, 'ACCEPTED', '物业已接单并派工，维修人员：张敏。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 15 MINUTE)),
(4, 'STARTED', '维修人员已到达现场，开始处理。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 1 HOUR)),
(4, 'COMPLETED', '维修完成：已更换 C 级锁芯并完成调试，门锁恢复正常使用。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 3 HOUR)),
(5, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 6, '周舟', 'OWNER', DATE_SUB(@now, INTERVAL 5 DAY)),
(5, 'ACCEPTED', '物业已接单并派工，维修人员：李强。', 3, '李强', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 30 MINUTE)),
(5, 'STARTED', '维修人员已到达现场，开始处理。', 3, '李强', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 1 HOUR)),
(5, 'COMPLETED', '维修完成：已更换窗框密封条并打胶处理，待观察。', 3, '李强', 'STAFF', DATE_SUB(@now, INTERVAL 3 DAY)),
(5, 'REJECTED', '业主不认可处理结果，申请重新处理：雨后仍有渗水，请重新检查窗框密封胶。', 6, '周舟', 'OWNER', DATE_SUB(@now, INTERVAL 2 DAY)),
(6, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 6, '周舟', 'OWNER', DATE_SUB(@now, INTERVAL 20 MINUTE)),
(7, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 4 DAY)),
(7, 'ACCEPTED', '物业已接单并派工，维修人员：张敏。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 4 DAY), INTERVAL 15 MINUTE)),
(7, 'STARTED', '维修人员已到达现场，开始处理。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 4 DAY), INTERVAL 1 HOUR)),
(7, 'COMPLETED', '维修完成：已加固外机支架并补充减震垫，试机 20 分钟无异响。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 1 DAY)),
(7, 'CONFIRMED', '业主确认维修结果。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 10 HOUR)),
(8, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 5, '林悦', 'OWNER', DATE_SUB(@now, INTERVAL 10 DAY)),
(8, 'ACCEPTED', '物业已接单并派工，维修人员：张敏。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 10 DAY), INTERVAL 10 MINUTE)),
(8, 'STARTED', '维修人员已到达现场，开始处理。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 10 DAY), INTERVAL 40 MINUTE)),
(8, 'COMPLETED', '维修完成：已更换楼道感应开关及 LED 灯泡。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 9 DAY)),
(8, 'CONFIRMED', '业主确认维修结果。', 5, '林悦', 'OWNER', DATE_ADD(DATE_SUB(@now, INTERVAL 9 DAY), INTERVAL 2 HOUR)),
(8, 'EVALUATED', '业主完成服务评价：4 星，处理较快，但希望后续多巡查公共照明。', 5, '林悦', 'OWNER', DATE_SUB(@now, INTERVAL 8 DAY)),
(9, 'SUBMITTED', '业主提交报修工单，等待物业受理。', 6, '周舟', 'OWNER', DATE_SUB(@now, INTERVAL 40 MINUTE)),
(9, 'ACCEPTED', '物业已接单并派工，维修人员：李强。', 3, '李强', 'STAFF', DATE_SUB(@now, INTERVAL 10 MINUTE));

-- ---------- 便民诉求与投诉 ----------
INSERT INTO appeals
(id, appeal_no, community_id, building_id, room_id, owner_user_id, type, category, title, content, contact_phone, status,
 handler_id, handler_name, result, replied_at, completed_at, supervise_count, last_supervised_at, created_at, updated_at)
VALUES
(1, CONCAT('AP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 6 DAY), '%Y%m%d'), '-0001'), 1, 1, 1, 4, 'APPEAL', '环境卫生',
 '1号楼垃圾分类点清运不及时', '1号楼东侧垃圾分类点连续两天未及时清运，垃圾满溢且有异味，希望物业增加清运频次并及时冲洗地面。', '13800000011', 'COMPLETED',
 2, '张敏', '已协调保洁班组将清运频次由每日 1 次调整为每日 2 次，并完成垃圾点位冲洗消杀。后续将纳入日常巡检。', DATE_SUB(@now, INTERVAL 5 DAY), DATE_SUB(@now, INTERVAL 4 DAY), 1, DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 4 HOUR),
 DATE_SUB(@now, INTERVAL 6 DAY), DATE_SUB(@now, INTERVAL 4 DAY)),
(2, CONCAT('AP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 2 DAY), '%Y%m%d'), '-0002'), 1, 2, 5, 5, 'COMPLAINT', '停车管理',
 '地下车库车辆占用消防通道', '连续几晚有车辆停放在 B2 层消防通道转弯处，影响通行且存在安全隐患，请物业核实处理并加强巡查。', '13800000012', 'REPLIED',
 2, '张敏', '已核实并联系车主挪车，在消防通道增设禁停标识与反光锥，并安排秩序岗每日 20:00 后重点巡查。', DATE_SUB(@now, INTERVAL 1 DAY), NULL, 0, NULL,
 DATE_SUB(@now, INTERVAL 2 DAY), DATE_SUB(@now, INTERVAL 1 DAY)),
(3, CONCAT('AP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 1 DAY), '%Y%m%d'), '-0003'), 1, 1, 4, 4, 'APPEAL', '设施设备',
 '2号楼单元门禁失灵', '2号楼 1 单元门禁刷卡后无法自动开门，只能等住户从楼内开门，老人和快递员进出都非常不方便，请尽快维修。', '13800000011', 'PROCESSING',
 2, '张敏', NULL, NULL, NULL, 1, DATE_SUB(@now, INTERVAL 6 HOUR),
 DATE_SUB(@now, INTERVAL 1 DAY), DATE_SUB(@now, INTERVAL 18 HOUR)),
(4, CONCAT('AP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 3 HOUR), '%Y%m%d'), '-0004'), 2, 4, 8, 6, 'COMPLAINT', '噪音扰民',
 '周末装修噪音扰民', '周六上午 7:30 开始楼上就在使用电钻，持续到中午，严重影响休息，请物业按装修管理规定处理。', '13800000013', 'PENDING',
 NULL, NULL, NULL, NULL, NULL, 0, NULL, DATE_SUB(@now, INTERVAL 3 HOUR), DATE_SUB(@now, INTERVAL 3 HOUR)),
(5, CONCAT('AP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 1 DAY), '%Y%m%d'), '-0005'), 2, 4, 9, 6, 'APPEAL', '物业服务',
 '建议在小区增设快递柜', '目前快递统一放在东门保安亭旁，遇到下雨天容易淋湿，建议在小区公共区域增设智能快递柜，方便居民收取快递。', '13800000013', 'ACCEPTED',
 3, '李强', NULL, NULL, NULL, 0, NULL, DATE_SUB(@now, INTERVAL 1 DAY), DATE_SUB(@now, INTERVAL 3 HOUR)),
(6, CONCAT('AP', DATE_FORMAT(DATE_SUB(@today, INTERVAL 8 HOUR), '%Y%m%d'), '-0006'), 1, 2, 5, 5, 'APPEAL', '其他',
 '希望增设儿童游乐设施', '小区内儿童较多，但缺少滑梯、秋千等游乐设施，希望物业结合公共区域改造增设一处儿童活动角。', '13800000012', 'PENDING',
 NULL, NULL, NULL, NULL, NULL, 0, NULL, DATE_SUB(@now, INTERVAL 8 HOUR), DATE_SUB(@now, INTERVAL 8 HOUR));

INSERT INTO appeal_events (appeal_id, event_type, description, operator_id, operator_name, operator_role, created_at) VALUES
(1, 'SUBMITTED', '业主提交便民诉求，等待物业受理。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 6 DAY)),
(1, 'ACCEPTED', '物业已受理诉求，处理人：张敏。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 6 DAY), INTERVAL 1 HOUR)),
(1, 'PROCESSING', '物业已开始处理，正在协调保洁班组调整清运频次。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 6 DAY), INTERVAL 2 HOUR)),
(1, 'SUPERVISED', '业主发起督办：垃圾已堆积两天，请尽快处理。', 4, '陈晨', 'OWNER', DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 4 HOUR)),
(1, 'REPLIED', '物业反馈处理结果：已协调保洁班组将清运频次调整为每日 2 次，并完成点位冲洗消杀。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 5 DAY)),
(1, 'COMPLETED', '业主确认办结。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 4 DAY)),
(2, 'SUBMITTED', '业主提交投诉，等待物业受理。', 5, '林悦', 'OWNER', DATE_SUB(@now, INTERVAL 2 DAY)),
(2, 'ACCEPTED', '物业已受理投诉，处理人：张敏。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 1 HOUR)),
(2, 'PROCESSING', '物业正在核实车辆信息并联系车主。', 2, '张敏', 'STAFF', DATE_ADD(DATE_SUB(@now, INTERVAL 2 DAY), INTERVAL 2 HOUR)),
(2, 'REPLIED', '物业反馈处理结果：已联系车主挪车并增设禁停标识，安排每日晚间重点巡查。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 1 DAY)),
(3, 'SUBMITTED', '业主提交便民诉求，等待物业受理。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 1 DAY)),
(3, 'ACCEPTED', '物业已受理诉求，处理人：张敏。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 20 HOUR)),
(3, 'PROCESSING', '物业已联系门禁维保单位安排上门检修。', 2, '张敏', 'STAFF', DATE_SUB(@now, INTERVAL 18 HOUR)),
(3, 'SUPERVISED', '业主发起督办：门禁已失灵两天，请尽快安排维修。', 4, '陈晨', 'OWNER', DATE_SUB(@now, INTERVAL 6 HOUR)),
(4, 'SUBMITTED', '业主提交投诉，等待物业受理。', 6, '周舟', 'OWNER', DATE_SUB(@now, INTERVAL 3 HOUR)),
(5, 'SUBMITTED', '业主提交便民诉求，等待物业受理。', 6, '周舟', 'OWNER', DATE_SUB(@now, INTERVAL 1 DAY)),
(5, 'ACCEPTED', '物业已受理诉求，处理人：李强。', 3, '李强', 'STAFF', DATE_SUB(@now, INTERVAL 3 HOUR)),
(6, 'SUBMITTED', '业主提交便民诉求，等待物业受理。', 5, '林悦', 'OWNER', DATE_SUB(@now, INTERVAL 8 HOUR));

INSERT INTO appeal_supervisions (appeal_id, user_id, user_name, user_role, reason, created_at) VALUES
(1, 4, '陈晨', 'OWNER', '垃圾已堆积两天，请尽快处理。', DATE_ADD(DATE_SUB(@now, INTERVAL 5 DAY), INTERVAL 4 HOUR)),
(3, 4, '陈晨', 'OWNER', '门禁已失灵两天，请尽快安排维修。', DATE_SUB(@now, INTERVAL 6 HOUR));

-- ---------- 月度账单（当前月 + 上月，幂等键唯一） ----------
INSERT INTO bills (bill_no, community_id, owner_user_id, room_id, parking_space_id, fee_type, period, amount, due_date, status, source_key, generated_at, created_at, updated_at)
SELECT CONCAT('BL', REPLACE(p.period, '-', ''), 'P', LPAD(r.id, 4, '0')), r.community_id, r.owner_user_id, r.id, NULL,
       'PROPERTY', p.period, ROUND(r.area * fs.unit_price, 2), LAST_DAY(STR_TO_DATE(CONCAT(p.period, '-01'), '%Y-%m-%d')),
       'UNPAID', CONCAT('PROPERTY:', r.id, ':', p.period),
       @now, @now, @now
FROM rooms r
JOIN fee_standards fs ON fs.community_id = r.community_id AND fs.fee_type = 'PROPERTY' AND fs.status = 'ACTIVE'
CROSS JOIN (SELECT DATE_FORMAT(CURDATE(), '%Y-%m') COLLATE utf8mb4_unicode_ci AS period UNION ALL SELECT DATE_FORMAT(DATE_SUB(CURDATE(), INTERVAL 1 MONTH), '%Y-%m') COLLATE utf8mb4_unicode_ci) p
WHERE r.owner_user_id IS NOT NULL;

INSERT INTO bills (bill_no, community_id, owner_user_id, room_id, parking_space_id, fee_type, period, amount, due_date, status, source_key, generated_at, created_at, updated_at)
SELECT CONCAT('BL', REPLACE(p.period, '-', ''), 'K', LPAD(ps.id, 4, '0')), ps.community_id, ps.owner_user_id, NULL, ps.id,
       'PARKING', p.period, fs.unit_price, LAST_DAY(STR_TO_DATE(CONCAT(p.period, '-01'), '%Y-%m-%d')),
       'UNPAID', CONCAT('PARKING:', ps.id, ':', p.period),
       @now, @now, @now
FROM parking_spaces ps
JOIN fee_standards fs ON fs.community_id = ps.community_id AND fs.fee_type = 'PARKING' AND fs.status = 'ACTIVE'
CROSS JOIN (SELECT DATE_FORMAT(CURDATE(), '%Y-%m') COLLATE utf8mb4_unicode_ci AS period UNION ALL SELECT DATE_FORMAT(DATE_SUB(CURDATE(), INTERVAL 1 MONTH), '%Y-%m') COLLATE utf8mb4_unicode_ci) p
WHERE ps.owner_user_id IS NOT NULL AND ps.status = 'ACTIVE';

-- 上月：owner1、owner3 已缴清；owner2 逾期
UPDATE bills SET status = 'PAID', paid_at = DATE_SUB(@now, INTERVAL 15 DAY)
WHERE period = DATE_FORMAT(DATE_SUB(CURDATE(), INTERVAL 1 MONTH), '%Y-%m') COLLATE utf8mb4_unicode_ci AND owner_user_id IN (4, 6);
UPDATE bills SET status = 'OVERDUE'
WHERE period = DATE_FORMAT(DATE_SUB(CURDATE(), INTERVAL 1 MONTH), '%Y-%m') COLLATE utf8mb4_unicode_ci AND owner_user_id = 5;

-- 当前月：owner1 的 1-101 物业费与 B1-001 车位费已缴清
UPDATE bills SET status = 'PAID', paid_at = DATE_SUB(@now, INTERVAL 2 DAY)
WHERE period = DATE_FORMAT(CURDATE(), '%Y-%m') COLLATE utf8mb4_unicode_ci AND source_key IN (CONCAT('PROPERTY:1:', DATE_FORMAT(CURDATE(), '%Y-%m')), CONCAT('PARKING:1:', DATE_FORMAT(CURDATE(), '%Y-%m')));

INSERT INTO payments (payment_no, bill_id, owner_user_id, amount, pay_method, status, paid_at, remark, created_at)
SELECT CONCAT('PAY', REPLACE(b.bill_no, 'BL', '')), b.id, b.owner_user_id, b.amount,
       CASE WHEN b.fee_type = 'PARKING' THEN 'WECHAT' ELSE 'ALIPAY' END,
       'SUCCESS', b.paid_at, '演示种子缴费记录', b.paid_at
FROM bills b WHERE b.status = 'PAID';

-- ---------- 大修基金 ----------
INSERT INTO fund_deposits (id, community_id, building_id, depositor_name, room_no, amount, deposit_date, voucher_no, remark, created_by, created_at) VALUES
(1, 1, 1, '陈晨', '1-101', 120000.00, DATE_SUB(@today, INTERVAL 120 DAY), 'FD-2026-001', '首期住宅专项维修资金缴存', 2, DATE_SUB(@now, INTERVAL 120 DAY)),
(2, 1, 1, '林悦', '1-102', 85000.00, DATE_SUB(@today, INTERVAL 100 DAY), 'FD-2026-002', '住宅专项维修资金缴存', 2, DATE_SUB(@now, INTERVAL 100 DAY)),
(3, 1, 1, '陈晨', '1-202', 65000.00, DATE_SUB(@today, INTERVAL 70 DAY), 'FD-2026-003', '住宅专项维修资金续缴', 2, DATE_SUB(@now, INTERVAL 70 DAY)),
(4, 1, 2, '林悦', '2-101', 90000.00, DATE_SUB(@today, INTERVAL 110 DAY), 'FD-2026-004', '首期住宅专项维修资金缴存', 2, DATE_SUB(@now, INTERVAL 110 DAY)),
(5, 1, 2, '陈晨', '2-102', 60000.00, DATE_SUB(@today, INTERVAL 80 DAY), 'FD-2026-005', '住宅专项维修资金缴存', 2, DATE_SUB(@now, INTERVAL 80 DAY)),
(6, 1, 3, '物业代收', '3-101', 80000.00, DATE_SUB(@today, INTERVAL 90 DAY), 'FD-2026-006', '3号楼公共维修资金归集', 2, DATE_SUB(@now, INTERVAL 90 DAY)),
(7, 2, 4, '周舟', '1-101', 110000.00, DATE_SUB(@today, INTERVAL 130 DAY), 'FD-2026-007', '首期住宅专项维修资金缴存', 3, DATE_SUB(@now, INTERVAL 130 DAY)),
(8, 2, 4, '周舟', '1-102', 70000.00, DATE_SUB(@today, INTERVAL 60 DAY), 'FD-2026-008', '住宅专项维修资金续缴', 3, DATE_SUB(@now, INTERVAL 60 DAY)),
(9, 2, 5, '物业代收', '2-101', 75000.00, DATE_SUB(@today, INTERVAL 75 DAY), 'FD-2026-009', '2号楼公共维修资金归集', 3, DATE_SUB(@now, INTERVAL 75 DAY));

INSERT INTO fund_expenditures (id, community_id, building_id, project_name, amount, expense_date, supplier, description, voucher_no, created_by, created_at) VALUES
(1, 1, 1, '1号楼电梯钢丝绳更换及年检', 68000.00, DATE_SUB(@today, INTERVAL 45 DAY), '上海安达电梯工程有限公司', '1号楼 1 号客梯钢丝绳磨损超标，经业主代表现场确认后更换并完成年检。', 'FE-2026-001', 2, DATE_SUB(@now, INTERVAL 45 DAY)),
(2, 1, 1, '1号楼消防管道维修改造', 25000.00, DATE_SUB(@today, INTERVAL 20 DAY), '沪安消防设备有限公司', '更换锈蚀消防支管及阀门，完成打压测试。', 'FE-2026-002', 2, DATE_SUB(@now, INTERVAL 20 DAY)),
(3, 1, 2, '2号楼单元门禁系统升级', 40000.00, DATE_SUB(@today, INTERVAL 30 DAY), '杭州智居科技有限公司', '更换 2 号楼 2 个单元门禁主机及读卡器，支持人脸与刷卡开门。', 'FE-2026-003', 2, DATE_SUB(@now, INTERVAL 30 DAY)),
(4, 2, 4, '1号楼屋顶防水维修工程', 52000.00, DATE_SUB(@today, INTERVAL 25 DAY), '浙江宏建修缮工程有限公司', '对 1 号楼屋面女儿墙及防水层开裂区域进行整体修缮。', 'FE-2026-004', 3, DATE_SUB(@now, INTERVAL 25 DAY)),
(5, 2, 5, '2号楼楼道照明节能改造', 18000.00, DATE_SUB(@today, INTERVAL 15 DAY), '杭州亮景照明有限公司', '将楼道常亮灯具更换为雷达感应 LED 灯具，预计年节电约 35%。', 'FE-2026-005', 3, DATE_SUB(@now, INTERVAL 15 DAY));

INSERT INTO fund_accounts (id, community_id, building_id, deposit_total, expenditure_total, balance, updated_at) VALUES
(1, 1, 1, 270000.00, 93000.00, 177000.00, @now),
(2, 1, 2, 150000.00, 40000.00, 110000.00, @now),
(3, 1, 3, 80000.00, 0.00, 80000.00, @now),
(4, 2, 4, 180000.00, 52000.00, 128000.00, @now),
(5, 2, 5, 75000.00, 18000.00, 57000.00, @now);

-- ---------- 站内消息 ----------
INSERT INTO notifications (user_id, type, title, content, biz_type, biz_id, link, is_read, read_at, push_status, created_at) VALUES
(4, 'REPAIR', '报修已评价完成', '您对工单「厨房水龙头漏水」的服务评价已提交，感谢您的反馈。', 'REPAIR', 1, '/pages/repairs/detail?id=1', 1, DATE_ADD(DATE_SUB(@now, INTERVAL 6 DAY), INTERVAL 3 HOUR), 'MOCK', DATE_ADD(DATE_SUB(@now, INTERVAL 6 DAY), INTERVAL 2 HOUR)),
(4, 'ANNOUNCEMENT', '小区公告：关于冬季供暖设备检修的通知', '供暖设备检修期间部分楼栋可能出现短时水温波动，请提前做好安排。', 'ANNOUNCEMENT', 1, '/pages/announcements/detail?id=1', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 2 DAY)),
(4, 'BILL', '12月物业费账单已生成', '您本期共有 4 张账单待查看，请及时通过费用中心缴纳。', 'BILL', 0, '/pages/bills/list', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 12 HOUR)),
(5, 'REPAIR', '报修已完成，请确认', '工单「入户门锁损坏」已维修完成，请确认处理结果并进行服务评价。', 'REPAIR', 4, '/pages/repairs/detail?id=4', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 3 HOUR)),
(5, 'BILL', '费用逾期提醒', '您有 3 张账单已逾期，请尽快通过费用中心补缴，以免影响服务。', 'BILL', 0, '/pages/bills/list', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 1 DAY)),
(5, 'ANNOUNCEMENT', '装修通知：3号楼装修施工温馨提示', '3号楼 3-101 室将进行室内装修，请相邻住户注意关好门窗。', 'ANNOUNCEMENT', 2, '/pages/announcements/detail?id=2', 1, DATE_SUB(@now, INTERVAL 20 HOUR), 'MOCK', DATE_SUB(@now, INTERVAL 1 DAY)),
(6, 'REPAIR', '报修已退回，正在重新处理', '您反馈「阳台窗户渗水」仍有问题，物业已安排重新处理，请留意后续进度。', 'REPAIR', 5, '/pages/repairs/detail?id=5', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 2 DAY)),
(6, 'ANNOUNCEMENT', '电梯年检停运公告', '2号楼 2 号客梯将于明日上午 09:00—11:30 停运年检，请合理安排出行。', 'ANNOUNCEMENT', 6, '/pages/announcements/detail?id=6', 1, DATE_SUB(@now, INTERVAL 4 HOUR), 'MOCK', DATE_SUB(@now, INTERVAL 6 HOUR)),
(2, 'REPAIR', '新的报修工单待受理', '业主林悦提交了「卫生间下水道堵塞」，工单已超时，请及时受理。', 'REPAIR', 2, '/pages/repairs/detail?id=2', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 3 HOUR)),
(2, 'APPEAL', '诉求待受理提醒', '业主陈晨提交了「2号楼单元门禁失灵」并已督办，请尽快处理。', 'APPEAL', 3, '/pages/appeals/detail?id=3', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 6 HOUR)),
(3, 'REPAIR', '新的报修工单待受理', '业主周舟提交了「暖气片不热」，请及时受理。', 'REPAIR', 6, '/pages/repairs/detail?id=6', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 20 MINUTE)),
(1, 'SYSTEM', '系统提示', '演示环境已初始化：当前有 2 个小区、6 个账号、9 张报修工单与 6 条诉求记录。', 'SYSTEM', 0, '/pages/home/home', 0, NULL, 'MOCK', DATE_SUB(@now, INTERVAL 1 HOUR));

-- ---------- 操作审计示例 ----------
INSERT INTO audit_logs (user_id, username, user_name, user_role, action, resource_type, resource_id, summary, detail, result, method, path, ip, user_agent, created_at) VALUES
(2, 'staff1', '张敏', 'STAFF', '发布公告', '小区公告', '1', '发布公告：关于冬季供暖设备检修的通知', '{"note":"演示种子审计记录"}', 'SUCCESS', 'POST', '/api/announcements/1/publish', '127.0.0.1', 'seed-demo', DATE_SUB(@now, INTERVAL 2 DAY)),
(2, 'staff1', '张敏', 'STAFF', '受理报修工单', '报修工单', '1', '受理报修工单 RP-DEMO-0001，派工给张敏', '{"note":"演示种子审计记录"}', 'SUCCESS', 'POST', '/api/repairs/1/accept', '127.0.0.1', 'seed-demo', DATE_ADD(DATE_SUB(@now, INTERVAL 8 DAY), INTERVAL 30 MINUTE)),
(2, 'staff1', '张敏', 'STAFF', '生成月度账单', '费用账单', '账单批次', '生成月度账单并完成欠费状态初始化', '{"note":"演示种子审计记录"}', 'SUCCESS', 'POST', '/api/bills/generate', '127.0.0.1', 'seed-demo', DATE_SUB(@now, INTERVAL 2 DAY)),
(2, 'staff1', '张敏', 'STAFF', '登记大修基金缴存', '大修基金', 'FD-2026-006', '登记3号楼大修基金缴存 80000.00 元', '{"note":"演示种子审计记录"}', 'SUCCESS', 'POST', '/api/fund/deposits', '127.0.0.1', 'seed-demo', DATE_SUB(@now, INTERVAL 90 DAY));
