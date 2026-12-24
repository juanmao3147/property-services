-- ============================================================
-- 小区物业便民服务系统 · 初始化数据库结构
-- MySQL 8.x / utf8mb4 / InnoDB
-- ============================================================

CREATE TABLE communities (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(100) NOT NULL,
    address VARCHAR(255) NOT NULL,
    property_company VARCHAR(100) NULL,
    contact_phone VARCHAR(30) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_communities_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='小区';

CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(50) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    nickname VARCHAR(50) NULL,
    real_name VARCHAR(50) NOT NULL,
    phone VARCHAR(20) NULL,
    email VARCHAR(100) NULL,
    avatar_url VARCHAR(500) NULL,
    openid VARCHAR(100) NULL,
    community_id BIGINT NULL,
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1=正常 0=停用',
    last_login_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username),
    UNIQUE KEY uk_users_openid (openid),
    KEY idx_users_community (community_id),
    CONSTRAINT fk_users_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统用户（业主/物业工作人员/管理员）';

CREATE TABLE roles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(50) NOT NULL,
    description VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_roles_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色';

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, role_id),
    KEY idx_user_roles_role (role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户-角色（多角色）';

CREATE TABLE buildings (
    id BIGINT NOT NULL AUTO_INCREMENT,
    community_id BIGINT NOT NULL,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(50) NOT NULL,
    floors INT NOT NULL DEFAULT 1,
    total_units INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_buildings_community_name (community_id, name),
    UNIQUE KEY uk_buildings_community_code (community_id, code),
    CONSTRAINT fk_buildings_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='楼栋';

CREATE TABLE rooms (
    id BIGINT NOT NULL AUTO_INCREMENT,
    community_id BIGINT NOT NULL,
    building_id BIGINT NOT NULL,
    room_no VARCHAR(30) NOT NULL,
    area DECIMAL(8, 2) NOT NULL,
    owner_user_id BIGINT NULL,
    occupancy_status VARCHAR(20) NOT NULL DEFAULT 'OCCUPIED' COMMENT 'OCCUPIED=自住 VACANT=空置 RENOVATING=装修中',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rooms_building_room (building_id, room_no),
    KEY idx_rooms_community (community_id),
    KEY idx_rooms_owner (owner_user_id),
    CONSTRAINT fk_rooms_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_rooms_building FOREIGN KEY (building_id) REFERENCES buildings (id) ON DELETE RESTRICT,
    CONSTRAINT fk_rooms_owner FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='房屋';

CREATE TABLE announcements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    community_id BIGINT NOT NULL,
    category VARCHAR(20) NOT NULL COMMENT 'NOTICE=小区公告 RENOVATION=装修通知',
    title VARCHAR(150) NOT NULL,
    content TEXT NOT NULL,
    is_pinned TINYINT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT=草稿 PUBLISHED=已发布',
    published_at DATETIME NULL,
    publisher_id BIGINT NULL,
    view_count INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_announcements_community_status (community_id, status, published_at),
    KEY idx_announcements_category (category),
    CONSTRAINT fk_announcements_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_announcements_publisher FOREIGN KEY (publisher_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='小区公告与装修通知';

CREATE TABLE repair_orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_no VARCHAR(40) NOT NULL,
    community_id BIGINT NOT NULL,
    building_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    owner_user_id BIGINT NOT NULL,
    category VARCHAR(30) NOT NULL,
    title VARCHAR(120) NOT NULL,
    description TEXT NOT NULL,
    contact_name VARCHAR(50) NOT NULL,
    contact_phone VARCHAR(20) NOT NULL,
    urgency VARCHAR(20) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL=普通 URGENT=紧急',
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ASSIGNED/PROCESSING/PENDING_CONFIRM/REWORK/CONFIRMED/EVALUATED',
    images TEXT NULL COMMENT '报修图片 URL JSON 数组',
    acceptor_id BIGINT NULL,
    acceptor_name VARCHAR(50) NULL,
    worker_name VARCHAR(50) NULL,
    assigned_at DATETIME NULL,
    accepted_at DATETIME NULL,
    started_at DATETIME NULL,
    completed_at DATETIME NULL,
    repair_result TEXT NULL,
    complete_images TEXT NULL COMMENT '完工图片 URL JSON 数组',
    confirmed_at DATETIME NULL,
    evaluation_score TINYINT NULL,
    evaluation_comment VARCHAR(500) NULL,
    evaluated_at DATETIME NULL,
    rework_count INT NOT NULL DEFAULT 0,
    rework_reason VARCHAR(500) NULL,
    accept_deadline DATETIME NOT NULL,
    process_deadline DATETIME NULL,
    reminder_count INT NOT NULL DEFAULT 0,
    escalated TINYINT NOT NULL DEFAULT 0,
    escalated_at DATETIME NULL,
    escalation_level INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_repair_orders_no (order_no),
    KEY idx_repair_community_status (community_id, status),
    KEY idx_repair_owner (owner_user_id),
    KEY idx_repair_accept_deadline (accept_deadline),
    KEY idx_repair_process_deadline (process_deadline),
    KEY idx_repair_created (created_at),
    CONSTRAINT fk_repair_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_repair_building FOREIGN KEY (building_id) REFERENCES buildings (id) ON DELETE RESTRICT,
    CONSTRAINT fk_repair_room FOREIGN KEY (room_id) REFERENCES rooms (id) ON DELETE RESTRICT,
    CONSTRAINT fk_repair_owner FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_repair_acceptor FOREIGN KEY (acceptor_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='报修工单';

CREATE TABLE repair_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    repair_id BIGINT NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    operator_id BIGINT NULL,
    operator_name VARCHAR(50) NULL,
    operator_role VARCHAR(50) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_repair_events_repair (repair_id, created_at),
    CONSTRAINT fk_repair_events_repair FOREIGN KEY (repair_id) REFERENCES repair_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_repair_events_operator FOREIGN KEY (operator_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='报修工单流转轨迹';

CREATE TABLE appeals (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appeal_no VARCHAR(40) NOT NULL,
    community_id BIGINT NOT NULL,
    building_id BIGINT NOT NULL,
    room_id BIGINT NOT NULL,
    owner_user_id BIGINT NOT NULL,
    type VARCHAR(20) NOT NULL COMMENT 'APPEAL=便民诉求 COMPLAINT=投诉',
    category VARCHAR(40) NOT NULL,
    title VARCHAR(120) NOT NULL,
    content TEXT NOT NULL,
    contact_phone VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACCEPTED/PROCESSING/REPLIED/COMPLETED',
    handler_id BIGINT NULL,
    handler_name VARCHAR(50) NULL,
    result VARCHAR(1000) NULL,
    replied_at DATETIME NULL,
    completed_at DATETIME NULL,
    supervise_count INT NOT NULL DEFAULT 0,
    last_supervised_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_appeals_no (appeal_no),
    KEY idx_appeals_community_status (community_id, status),
    KEY idx_appeals_owner (owner_user_id),
    KEY idx_appeals_created (created_at),
    CONSTRAINT fk_appeals_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appeals_building FOREIGN KEY (building_id) REFERENCES buildings (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appeals_room FOREIGN KEY (room_id) REFERENCES rooms (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appeals_owner FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appeals_handler FOREIGN KEY (handler_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='便民诉求与投诉';

CREATE TABLE appeal_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appeal_id BIGINT NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    operator_id BIGINT NULL,
    operator_name VARCHAR(50) NULL,
    operator_role VARCHAR(50) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_appeal_events_appeal (appeal_id, created_at),
    CONSTRAINT fk_appeal_events_appeal FOREIGN KEY (appeal_id) REFERENCES appeals (id) ON DELETE CASCADE,
    CONSTRAINT fk_appeal_events_operator FOREIGN KEY (operator_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='诉求办理轨迹';

CREATE TABLE appeal_supervisions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    appeal_id BIGINT NOT NULL,
    user_id BIGINT NULL,
    user_name VARCHAR(50) NULL,
    user_role VARCHAR(50) NULL,
    reason VARCHAR(500) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_appeal_supervisions_appeal (appeal_id, created_at),
    CONSTRAINT fk_appeal_supervisions_appeal FOREIGN KEY (appeal_id) REFERENCES appeals (id) ON DELETE CASCADE,
    CONSTRAINT fk_appeal_supervisions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='诉求督办记录';

CREATE TABLE fee_standards (
    id BIGINT NOT NULL AUTO_INCREMENT,
    community_id BIGINT NOT NULL,
    fee_type VARCHAR(20) NOT NULL COMMENT 'PROPERTY=物业费 PARKING=停车费',
    name VARCHAR(80) NOT NULL,
    unit_price DECIMAL(10, 2) NOT NULL,
    unit VARCHAR(30) NOT NULL,
    effective_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/INACTIVE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_fee_standards_community_type (community_id, fee_type),
    CONSTRAINT fk_fee_standards_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='收费标准';

CREATE TABLE parking_spaces (
    id BIGINT NOT NULL AUTO_INCREMENT,
    community_id BIGINT NOT NULL,
    building_id BIGINT NULL,
    space_no VARCHAR(30) NOT NULL,
    owner_user_id BIGINT NULL,
    plate_number VARCHAR(20) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/INACTIVE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_parking_community_space (community_id, space_no),
    KEY idx_parking_owner (owner_user_id),
    CONSTRAINT fk_parking_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_parking_building FOREIGN KEY (building_id) REFERENCES buildings (id) ON DELETE SET NULL,
    CONSTRAINT fk_parking_owner FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='停车位';

CREATE TABLE bills (
    id BIGINT NOT NULL AUTO_INCREMENT,
    bill_no VARCHAR(40) NOT NULL,
    community_id BIGINT NOT NULL,
    owner_user_id BIGINT NOT NULL,
    room_id BIGINT NULL,
    parking_space_id BIGINT NULL,
    fee_type VARCHAR(20) NOT NULL COMMENT 'PROPERTY=物业费 PARKING=停车费',
    period CHAR(7) NOT NULL COMMENT '账期 YYYY-MM',
    amount DECIMAL(12, 2) NOT NULL,
    due_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'UNPAID' COMMENT 'UNPAID=待缴费 PAID=已缴清 OVERDUE=已逾期',
    paid_at DATETIME NULL,
    description VARCHAR(255) NULL,
    source_key VARCHAR(100) NOT NULL COMMENT '幂等键 例如 PROPERTY:房间ID:账期',
    generated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_bills_no (bill_no),
    UNIQUE KEY uk_bills_source_key (source_key),
    KEY idx_bills_owner_period (owner_user_id, period),
    KEY idx_bills_community_status (community_id, status),
    KEY idx_bills_period (period),
    KEY idx_bills_due_date (due_date),
    CONSTRAINT fk_bills_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bills_owner FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bills_room FOREIGN KEY (room_id) REFERENCES rooms (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bills_parking FOREIGN KEY (parking_space_id) REFERENCES parking_spaces (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='月度费用账单';

CREATE TABLE payments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    payment_no VARCHAR(40) NOT NULL,
    bill_id BIGINT NOT NULL,
    owner_user_id BIGINT NOT NULL,
    amount DECIMAL(12, 2) NOT NULL,
    pay_method VARCHAR(20) NOT NULL COMMENT 'WECHAT/ALIPAY/BANK',
    status VARCHAR(20) NOT NULL DEFAULT 'SUCCESS',
    paid_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    remark VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_payments_no (payment_no),
    UNIQUE KEY uk_payments_bill (bill_id),
    KEY idx_payments_owner (owner_user_id),
    KEY idx_payments_paid_at (paid_at),
    CONSTRAINT fk_payments_bill FOREIGN KEY (bill_id) REFERENCES bills (id) ON DELETE RESTRICT,
    CONSTRAINT fk_payments_owner FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='缴费记录';

CREATE TABLE fund_deposits (
    id BIGINT NOT NULL AUTO_INCREMENT,
    community_id BIGINT NOT NULL,
    building_id BIGINT NOT NULL,
    depositor_name VARCHAR(50) NOT NULL,
    room_no VARCHAR(30) NULL,
    amount DECIMAL(14, 2) NOT NULL,
    deposit_date DATE NOT NULL,
    voucher_no VARCHAR(50) NULL,
    remark VARCHAR(255) NULL,
    created_by BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_fund_deposits_building (building_id, deposit_date),
    CONSTRAINT fk_fund_deposits_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_fund_deposits_building FOREIGN KEY (building_id) REFERENCES buildings (id) ON DELETE RESTRICT,
    CONSTRAINT fk_fund_deposits_creator FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大修基金缴存记录';

CREATE TABLE fund_expenditures (
    id BIGINT NOT NULL AUTO_INCREMENT,
    community_id BIGINT NOT NULL,
    building_id BIGINT NOT NULL,
    project_name VARCHAR(150) NOT NULL,
    amount DECIMAL(14, 2) NOT NULL,
    expense_date DATE NOT NULL,
    supplier VARCHAR(150) NULL,
    description VARCHAR(500) NULL,
    voucher_no VARCHAR(50) NULL,
    created_by BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_fund_expenditures_building (building_id, expense_date),
    CONSTRAINT fk_fund_expenditures_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_fund_expenditures_building FOREIGN KEY (building_id) REFERENCES buildings (id) ON DELETE RESTRICT,
    CONSTRAINT fk_fund_expenditures_creator FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大修基金项目支出记录';

CREATE TABLE fund_accounts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    community_id BIGINT NOT NULL,
    building_id BIGINT NOT NULL,
    deposit_total DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    expenditure_total DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    balance DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_fund_accounts_building (building_id),
    CONSTRAINT fk_fund_accounts_community FOREIGN KEY (community_id) REFERENCES communities (id) ON DELETE RESTRICT,
    CONSTRAINT fk_fund_accounts_building FOREIGN KEY (building_id) REFERENCES buildings (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='大修基金分楼栋余额台账（公示校验口径）';

CREATE TABLE notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    type VARCHAR(30) NOT NULL COMMENT 'REPAIR/APPEAL/BILL/ANNOUNCEMENT/FUND/SYSTEM',
    title VARCHAR(150) NOT NULL,
    content VARCHAR(1000) NOT NULL,
    biz_type VARCHAR(30) NULL,
    biz_id BIGINT NULL,
    link VARCHAR(255) NULL,
    is_read TINYINT NOT NULL DEFAULT 0,
    read_at DATETIME NULL,
    push_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/MOCK/SENT/FAILED/SKIPPED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_notifications_user_read (user_id, is_read, created_at),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='站内消息与微信订阅消息推送记录';

CREATE TABLE audit_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NULL,
    username VARCHAR(50) NULL,
    user_name VARCHAR(50) NULL,
    user_role VARCHAR(100) NULL,
    action VARCHAR(100) NOT NULL,
    resource_type VARCHAR(50) NULL,
    resource_id VARCHAR(64) NULL,
    summary VARCHAR(255) NULL,
    detail TEXT NULL,
    result VARCHAR(16) NOT NULL DEFAULT 'SUCCESS',
    method VARCHAR(10) NULL,
    path VARCHAR(255) NULL,
    ip VARCHAR(64) NULL,
    user_agent VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_audit_created (created_at),
    KEY idx_audit_user (user_id),
    KEY idx_audit_action (action),
    KEY idx_audit_resource (resource_type, resource_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='关键业务操作审计日志';
