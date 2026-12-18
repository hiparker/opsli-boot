-- MySQL 8。升级前先备份，暂停生成和同步。此脚本可重复执行。
CREATE TABLE IF NOT EXISTS gen_inspection_history (
  id BIGINT NOT NULL AUTO_INCREMENT,
  tenant_id VARCHAR(64) NOT NULL,
  user_id VARCHAR(64) NOT NULL,
  table_id VARCHAR(64) NOT NULL,
  table_name VARCHAR(64) NOT NULL,
  table_exists TINYINT NOT NULL,
  difference_count INT NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  snapshot MEDIUMBLOB NOT NULL COMMENT '检测结果和字段定义，不含业务数据',
  PRIMARY KEY (id),
  KEY idx_inspection_owner (tenant_id,user_id,table_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
