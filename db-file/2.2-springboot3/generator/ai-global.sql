-- 平台 AI 总开关及可信地址。NULL 表示继承已有部署，空列表表示拒绝所有自定义地址。
CREATE TABLE IF NOT EXISTS gen_ai_global (
    id TINYINT NOT NULL PRIMARY KEY,
    enabled TINYINT NULL,
    allowed_endpoints TEXT NULL,
    key_initialized TINYINT NOT NULL DEFAULT 0,
    version INT NOT NULL DEFAULT 0,
    updated_by VARCHAR(64) NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO gen_ai_global (id) SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM gen_ai_global WHERE id=1);
