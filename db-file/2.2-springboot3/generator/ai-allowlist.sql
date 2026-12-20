-- MySQL 8，先执行 ai-global.sql。NULL 沿用旧版策略，保留已有名单（包括显式空名单）。
SET @opsli_allowlist_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
            AND table_name = 'gen_ai_global' AND column_name = 'allowlist_enabled'),
    'SELECT 1',
    'ALTER TABLE gen_ai_global ADD COLUMN allowlist_enabled TINYINT NULL'
);
PREPARE opsli_allowlist_stmt FROM @opsli_allowlist_ddl;
EXECUTE opsli_allowlist_stmt;
DEALLOCATE PREPARE opsli_allowlist_stmt;
