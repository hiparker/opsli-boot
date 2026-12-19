-- MySQL 8。先备份，再执行此脚本，更新全部后端后再更新双 React
-- 仅保存生成器定义之间的默认关联，不创建业务表、数据库外键、菜单或权限
CREATE TABLE IF NOT EXISTS gen_design_relation (
  table_id BIGINT NOT NULL,
  child_table_id BIGINT NOT NULL,
  foreign_key_name VARCHAR(64) NOT NULL,
  PRIMARY KEY (table_id),
  KEY idx_design_child (child_table_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
