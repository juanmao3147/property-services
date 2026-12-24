-- 在 MySQL 容器首次初始化时执行：补充开发/自动化测试使用的管理账号与测试库。
-- 生产环境请通过环境变量/密钥管理替换默认密码，并按最小权限原则收敛。
CREATE USER IF NOT EXISTS 'dbadmin'@'%' IDENTIFIED BY 'dbadmin';
GRANT ALL PRIVILEGES ON *.* TO 'dbadmin'@'%' WITH GRANT OPTION;
CREATE DATABASE IF NOT EXISTS property_services_test CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL PRIVILEGES ON property_services_test.* TO 'prop'@'%';
FLUSH PRIVILEGES;
