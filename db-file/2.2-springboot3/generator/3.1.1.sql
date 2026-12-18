-- MySQL 8，先升级数据库，再升级全部后端和 React 客户端。不修改原有生成记录。
CREATE TABLE IF NOT EXISTS gen_code_history (
  id BIGINT NOT NULL AUTO_INCREMENT,
  tenant_id VARCHAR(64) NOT NULL,
  user_id VARCHAR(64) NOT NULL,
  table_id VARCHAR(64) NOT NULL,
  title VARCHAR(255) NOT NULL,
  file_count INT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  snapshot LONGBLOB NOT NULL COMMENT 'GZIP JSON，生成配置、时间和实际下载文件',
  PRIMARY KEY (id),
  KEY idx_gen_history_owner (tenant_id,user_id,table_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
