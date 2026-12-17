package org.opsli.modulars.system.inbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.opsli.api.web.system.inbox.InboxApi.InboxPage;
import org.opsli.api.web.system.inbox.InboxApi.Message;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.utils.UserUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;

@Service
@Slf4j
@RequiredArgsConstructor
public class InboxService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String SCOPE = " WHERE tenant_id = ? AND recipient_id = ? AND hidden_at IS NULL";
    private final JdbcTemplate jdbc;
    private final GlobalProperties properties;
    private final InboxStreams streams;

    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter subscribe() {
        return streams.subscribe(owner());
    }

    private int changed(Owner owner, int rows) {
        if (rows > 0) streams.changed(owner.tenant(), java.util.Set.of(owner.recipient()));
        return rows;
    }

    // Keep the original principal when impersonating a tenant administrator.
    record Owner(String tenant, String recipient) {
        static Owner of(UserModel source) {
            String tenant = source.getSwitchTenantId();
            if (tenant == null || tenant.isBlank()) tenant = source.getTenantId();
            if (tenant == null || tenant.isBlank() || source.getId() == null || source.getId().isBlank()) {
                throw new IllegalStateException("无法确认消息接收人");
            }
            return new Owner(tenant, source.getId());
        }
    }

    Owner owner() {
        return Owner.of(UserUtil.getUserBySource());
    }

    Owner writable() {
        if (properties.isEnableDemo() && (UserUtil.SUPER_ADMIN == null
                || !UserUtil.SUPER_ADMIN.equals(UserUtil.getUser().getUsername()))) {
            throw new ServiceException(CoreMsg.EXCEPTION_ENABLE_DEMO);
        }
        return owner();
    }

    // Delivery is best-effort. An unavailable inbox must not turn a completed operation into a retry.
    public void deliver(UserModel source, String category, String title, String content) {
        try {
            Owner owner = source == null ? owner() : Owner.of(source);
            jdbc.update("""
                    INSERT INTO sys_inbox_message(tenant_id,recipient_id,category,title,content,created_at)
                    VALUES (?,?,?,?,?,?)
                    """, owner.tenant, owner.recipient, category, title, content, LocalDateTime.now(ZONE));
            changed(owner, 1);
        } catch (RuntimeException failure) {
            log.warn("站内通知写入失败，类型 {}", category, failure);
        }
    }

    private long count(Owner owner, String scope) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM sys_inbox_message" + scope,
                Long.class, owner.tenant, owner.recipient);
    }

    public long unread() {
        return count(owner(), SCOPE + " AND read_at IS NULL");
    }

    public InboxPage page(int page, boolean unread, int size) {
        int pageSize = Math.clamp(size, 1, 5);
        Owner owner = owner();
        String scope = SCOPE + (unread ? " AND read_at IS NULL" : "");
        long total = count(owner, scope);
        long offset = (Math.max(1, page) - 1L) * pageSize;
        var rows = jdbc.query("""
                SELECT id, category, title, content, created_at, read_at
                FROM sys_inbox_message
                """ + scope + " ORDER BY id DESC LIMIT ? OFFSET ?",
                (rs, index) -> new Message(rs.getString("id"), rs.getString("category"),
                        rs.getString("title"), rs.getString("content"),
                        TIME.format(rs.getObject("created_at", LocalDateTime.class)), rs.getTimestamp("read_at") != null),
                owner.tenant, owner.recipient, pageSize, offset);
        return new InboxPage(rows, total);
    }

    public int markRead(long id, boolean through) {
        Owner owner = writable();
        return changed(owner, jdbc.update("UPDATE sys_inbox_message SET read_at = ?" + SCOPE
                + " AND read_at IS NULL AND id " + (through ? "<= ?" : "= ?"),
                LocalDateTime.now(ZONE), owner.tenant, owner.recipient, id));
    }

    public int delete(long id) {
        Owner owner = writable();
        int hidden = jdbc.update("UPDATE sys_inbox_message SET hidden_at = ?" + SCOPE
                + " AND id = ? AND notice_id IS NOT NULL", LocalDateTime.now(ZONE), owner.tenant, owner.recipient, id);
        if (hidden > 0) return changed(owner, hidden);
        return changed(owner, jdbc.update("DELETE FROM sys_inbox_message" + SCOPE + " AND id = ? AND notice_id IS NULL",
                owner.tenant, owner.recipient, id));
    }
}
