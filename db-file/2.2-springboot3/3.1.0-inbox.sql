-- Apply once to the existing OPSLI database before updating the application.
CREATE TABLE IF NOT EXISTS sys_inbox_message (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id VARCHAR(64) NOT NULL,
    recipient_id VARCHAR(64) NOT NULL,
    category VARCHAR(24) NOT NULL,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(500) NOT NULL,
    created_at DATETIME NOT NULL,
    read_at DATETIME NULL DEFAULT NULL,
    PRIMARY KEY (id),
    INDEX idx_inbox_page (tenant_id, recipient_id, id),
    INDEX idx_inbox_unread (tenant_id, recipient_id, read_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
