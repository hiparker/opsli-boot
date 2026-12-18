-- 仅新增生成器内部表。升级前备份，勿重放初始化 SQL。
CREATE TABLE IF NOT EXISTS gen_code_plan (
  id CHAR(36) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  user_id VARCHAR(64) NOT NULL,
  name VARCHAR(50) NOT NULL,
  config TEXT NOT NULL COMMENT '公共参数和按顺序排列的表配置，不含源码、预览指纹和生成记录版本',
  version INT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_gen_plan_owner (tenant_id,user_id,name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS gen_code_file (
  tenant_id VARCHAR(64) NOT NULL,
  user_id VARCHAR(64) NOT NULL,
  table_id VARCHAR(64) NOT NULL,
  template_id VARCHAR(64) NOT NULL,
  path_hash CHAR(64) CHARACTER SET ascii NOT NULL,
  content_hash CHAR(64) CHARACTER SET ascii NOT NULL,
  PRIMARY KEY (tenant_id,user_id,table_id,template_id,path_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
