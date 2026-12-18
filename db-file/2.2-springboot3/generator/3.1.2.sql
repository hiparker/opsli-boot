-- 个人代码生成预设，已有数据库只需执行一次，兼容重复执行
CREATE TABLE IF NOT EXISTS gen_code_preset (
  id CHAR(36) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  user_id VARCHAR(64) NOT NULL,
  table_type VARCHAR(30) NOT NULL,
  name VARCHAR(50) NOT NULL,
  package_name VARCHAR(255) NOT NULL,
  module_name VARCHAR(40) NOT NULL,
  author_name VARCHAR(64) NOT NULL,
  template_id VARCHAR(64) NOT NULL,
  version INT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_gen_preset_owner (tenant_id, user_id, table_type, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
