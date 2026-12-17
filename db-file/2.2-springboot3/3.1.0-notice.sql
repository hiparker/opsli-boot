-- Run after 3.1.0-inbox.sql. No role is granted publication rights automatically.
CREATE TABLE IF NOT EXISTS sys_notice_document (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id VARCHAR(64) NOT NULL,
    state VARCHAR(16) NOT NULL,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(500) NOT NULL,
    audience VARCHAR(12) NOT NULL,
    targets VARCHAR(2100) NOT NULL,
    version INT NOT NULL DEFAULT 1,
    updated_by VARCHAR(64) NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_notice_list (tenant_id, state, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

SET @notice_upgrade = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='sys_inbox_message' AND column_name='notice_id'),
    'SELECT 1',
    'ALTER TABLE sys_inbox_message ADD COLUMN notice_id BIGINT NULL, ADD COLUMN hidden_at DATETIME NULL,
     ADD UNIQUE INDEX idx_notice_recipient (tenant_id, notice_id, recipient_id)');
PREPARE notice_upgrade FROM @notice_upgrade;
EXECUTE notice_upgrade;
DEALLOCATE PREPARE notice_upgrade;

-- Reapply this script to upgrade an existing notice database. Do not infer the sender from a withdrawal.
SET @sender_upgrade = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='sys_notice_document' AND column_name='published_by'),
    'SELECT 1',
    'ALTER TABLE sys_notice_document ADD COLUMN published_by VARCHAR(64) NULL');
PREPARE sender_upgrade FROM @sender_upgrade;
EXECUTE sender_upgrade;
DEALLOCATE PREPARE sender_upgrade;

INSERT INTO sys_menu
(id, parent_id, parent_ids, menu_name, permissions, label, type, sort_no, version, create_by, create_time, update_by, update_time)
SELECT 310000000000000001, 1460639200696160257, '0,1460639200696160257,310000000000000001', '通知公告管理', 'system_notice_manage', '0,1', '2', 90, 1, 1, NOW(), 1, NOW()
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE permissions='system_notice_manage');
