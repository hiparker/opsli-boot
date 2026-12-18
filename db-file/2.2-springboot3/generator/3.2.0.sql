-- MySQL 8，升级前备份。配置与调用元数据分开存放，不保存明文密钥、需求或响应正文
CREATE TABLE IF NOT EXISTS gen_ai_setting (
  tenant_id VARCHAR(64) NOT NULL,
  model_name VARCHAR(128) NOT NULL,
  enabled TINYINT NOT NULL,
  timeout_seconds INT NOT NULL,
  daily_limit INT NOT NULL,
  version INT NOT NULL DEFAULT 0,
  updated_by VARCHAR(64) NOT NULL,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 第四轮，兼容已执行过前两轮脚本的库
CREATE TABLE IF NOT EXISTS gen_ai_provider (
  tenant_id VARCHAR(64) NOT NULL,
  endpoint VARCHAR(512) NOT NULL,
  sealed_key VARCHAR(3072) NOT NULL,
  PRIMARY KEY (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS gen_ai_call (
  id CHAR(36) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  user_id VARCHAR(64) NOT NULL,
  model_name VARCHAR(128) NOT NULL,
  purpose VARCHAR(12) NOT NULL,
  outcome VARCHAR(16) NOT NULL,
  started_at DATETIME(3) NOT NULL COMMENT 'Asia/Shanghai',
  elapsed_ms BIGINT DEFAULT NULL,
  prompt_tokens BIGINT DEFAULT NULL,
  completion_tokens BIGINT DEFAULT NULL,
  total_tokens BIGINT DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_tenant_time (tenant_id,started_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 从当前代码生成器菜单派生按钮，不修改角色授权
INSERT INTO sys_menu
(id,parent_id,parent_ids,menu_name,permissions,label,type,sort_no,version,create_by,create_time,update_by,update_time)
SELECT 320000000000000001,p.id,CONCAT(p.parent_ids,',320000000000000001'),'模型管理',
       'dev_generator_model',p.label,'2',95,1,1,NOW(),1,NOW()
FROM sys_menu p
WHERE p.id=(SELECT parent_id FROM sys_menu WHERE permissions='dev_generator_select' AND deleted='0' LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE permissions='dev_generator_model');
