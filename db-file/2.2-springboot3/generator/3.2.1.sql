-- MySQL 8，升级前备份。保留共享 sys_dict 和 sys_dict_detail，不修改原有数据或角色权限
-- 每个字典及其有序选项作为一个整体写入。先执行脚本，再更新全部后端，最后更新两个 React 前端
CREATE TABLE IF NOT EXISTS gen_design_dict (
  tenant_id VARCHAR(64) NOT NULL,
  type_code VARCHAR(64) NOT NULL,
  type_name VARCHAR(60) NOT NULL,
  options_json TEXT NOT NULL,
  create_by VARCHAR(64) NOT NULL,
  create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (tenant_id, type_code),
  UNIQUE KEY uk_design_dict_name (tenant_id, type_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
