package org.opsli.modulars.system.inbox;

import lombok.RequiredArgsConstructor;
import org.opsli.api.web.system.inbox.NotificationSender;
import org.opsli.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('system_notice_manage')")
public class NoticeService implements NotificationSender {
    private final JdbcTemplate jdbc;
    private final InboxService inbox;
    private final InboxStreams streams;
    private static final Pattern SLOT = Pattern.compile("\\{\\{([a-zA-Z][a-zA-Z0-9_]{0,31})}}");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public record Document(String id, Integer version, String state, String title, String content,
                           Audience audience, String updatedAt) {}
    public record Text(String title, String content) {}
    public record Option(String id, String name) {}
    public record Reader(String id, String name, String readAt) {}
    public record Stats(long total, long read, List<Reader> rows) {}
    public record Sent(Document document, String sentAt, String sender, long recipients, long read) {}
    public record Preview(int recipients, String fingerprint) {}
    public record Page<T>(long total, List<T> rows) {}

    private static LocalDateTime now() { return LocalDateTime.now(ZoneId.of("Asia/Shanghai")); }
    private static void check(boolean valid, String message) {
        if (!valid) throw new ServiceException(31001, message);
    }

    private static long key(String id) {
        check(id != null && id.matches("[1-9][0-9]{0,18}"), "无效编号");
        try { return Long.parseLong(id); }
        catch (NumberFormatException e) { throw new ServiceException(31001, "编号超出范围"); }
    }

    private static void changed(int rows) {
        if (rows != 1) throw new ServiceException(10107, "数据已变更，请刷新后重试");
    }

    private NamedParameterJdbcTemplate sql() { return new NamedParameterJdbcTemplate(jdbc); }

    private static final String FIELDS = "SELECT id,version,state,title,content,audience,targets,updated_at FROM sys_notice_document ";
    private static final org.springframework.jdbc.core.RowMapper<Document> DOCUMENT = (rs, index) ->
            new Document(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5),
                    new Audience(rs.getString(6), rs.getString(7).isEmpty() ? List.of() : List.of(rs.getString(7).split(","))),
                    TIME.format(rs.getTimestamp(8).toLocalDateTime()));

    private Document get(String tenant, String id) {
        var rows = jdbc.query(FIELDS + "WHERE tenant_id=? AND id=?", DOCUMENT, tenant, key(id));
        check(!rows.isEmpty(), "记录不存在");
        return rows.getFirst();
    }

    public Page<Document> list(String state, String query, int page) {
        check(List.of("notice", "template", "draft", "published", "withdrawn").contains(state), "状态无效");
        String scope = "WHERE tenant_id=? AND " + (state.equals("notice") ? "state<>?" : "state=?") + " AND title LIKE ?";
        Object[] args = {inbox.owner().tenant(), state.equals("notice") ? "template" : state, "%" + query.strip() + "%"};
        return new Page<>(jdbc.queryForObject("SELECT COUNT(*) FROM sys_notice_document " + scope, Long.class, args),
                jdbc.query(FIELDS + scope + " ORDER BY updated_at DESC,id DESC LIMIT 5 OFFSET " + offset(page, 5), DOCUMENT, args));
    }

    /** A recall changes updated_at and updated_by, but not the original delivery or its receipts. */
    public Page<Sent> records(String state, String query, int page) {
        check(List.of("sent", "published", "withdrawn").contains(state), "状态无效");
        var args = new MapSqlParameterSource("tenant", inbox.owner().tenant())
                .addValue("states", state.equals("sent") ? List.of("published", "withdrawn") : List.of(state))
                .addValue("q", "%" + query.strip() + "%").addValue("offset", offset(page, 5));
        String scope = " WHERE d.tenant_id=:tenant AND d.state IN (:states) AND d.title LIKE :q";
        long total = sql().queryForObject("SELECT COUNT(*) FROM sys_notice_document d" + scope, args, Long.class);
        String statement = """
                SELECT d.id,d.version,d.state,d.title,d.content,d.audience,d.targets,d.updated_at,
                       r.sent_at,r.recipients,r.read_count,
                       COALESCE(CONCAT(COALESCE(u.real_name,''),' (',u.username,')'),d.published_by) AS sender
                FROM sys_notice_document d
                JOIN (
                    SELECT notice_id, MIN(created_at) AS sent_at, COUNT(*) AS recipients, COUNT(read_at) AS read_count
                    FROM sys_inbox_message WHERE tenant_id=:tenant AND notice_id IS NOT NULL GROUP BY notice_id
                ) r ON d.id=r.notice_id
                LEFT JOIN sys_user u ON u.id=d.published_by AND u.tenant_id=d.tenant_id AND u.deleted='0'
                """ + scope + " ORDER BY r.sent_at DESC,d.id DESC LIMIT 5 OFFSET :offset";
        var rows = sql().query(statement, args, (rs, i) -> new Sent(DOCUMENT.mapRow(rs, i),
                TIME.format(rs.getTimestamp("sent_at").toLocalDateTime()), rs.getString("sender"),
                rs.getLong("recipients"), rs.getLong("read_count")));
        return new Page<>(total, rows);
    }

    private static long offset(int page, int size) { return Math.max(0L, (long) page - 1) * size; }

    private static String directory(String type) {
        return switch (type) {
            case "user" -> "SELECT id, CONCAT(COALESCE(real_name,''),' (',username,')') AS label FROM sys_user WHERE enable='1'";
            case "role" -> "SELECT id,role_name AS label FROM sys_role WHERE 1=1";
            case "org" -> "SELECT id,org_name AS label FROM sys_org WHERE 1=1";
            default -> throw new ServiceException(31001, "请选择发送范围");
        } + " AND tenant_id=:tenant AND deleted='0'";
    }

    public Page<Option> options(String type, String query, int page, List<String> ids) {
        String from = " FROM (" + directory(type) + ") d WHERE label LIKE :q";
        var args = new MapSqlParameterSource("tenant", inbox.owner().tenant()).addValue("q", "%" + query.strip() + "%");
        if (ids != null && !ids.isEmpty()) {
            check(ids.size() <= 100, "一次最多选择 100 项");
            args.addValue("ids", ids.stream().map(NoticeService::key).toList());
            from += " AND id IN (:ids)";
        }
        int size = ids == null || ids.isEmpty() ? 6 : 100;
        return new Page<>(sql().queryForObject("SELECT COUNT(*)" + from, args, Long.class),
                sql().query("SELECT id,label" + from + " ORDER BY id LIMIT " + size + " OFFSET " + offset(page, size),
                        args, (rs, i) -> new Option(rs.getString(1), rs.getString(2))));
    }

    private Set<String> recipients(String tenant, Audience audience) {
        check(audience != null && audience.type() != null && audience.ids() != null, "请选择发送范围");
        String type = audience.type();
        var args = new MapSqlParameterSource("tenant", tenant);
        String filter = "";
        if ("all".equals(type)) {
            check(audience.ids().isEmpty(), "全员通知不能指定其他对象");
        } else {
            check(!audience.ids().isEmpty() && audience.ids().size() <= 100, "请选择 1 至 100 项");
            var ids = audience.ids().stream().map(NoticeService::key).distinct().toList();
            args.addValue("ids", ids);
            int valid = sql().queryForObject("SELECT COUNT(*) FROM (" + directory(type)
                    + " AND id IN (:ids)) d", args, Integer.class);
            check(valid == ids.size(), "接收对象已失效，请重新选择");
            filter = switch (type) {
                case "user" -> " AND id IN (:ids)";
                case "role" -> " AND id IN (SELECT user_id FROM sys_user_role_ref WHERE role_id IN (:ids))";
                case "org" -> " AND id IN (SELECT user_id FROM sys_user_org_ref WHERE org_id IN (:ids))";
                default -> throw new ServiceException(31001, "无效范围");
            };
        }
        var result = new LinkedHashSet<>(sql().queryForList(
                "SELECT id FROM sys_user WHERE tenant_id=:tenant AND deleted='0' AND enable='1'" + filter + " ORDER BY id",
                args, String.class));
        check(!result.isEmpty(), "范围内没有启用的用户");
        return result;
    }

    private static Text text(String title, String content) {
        check(title != null && !title.isBlank() && title.length() <= 120, "标题必填，最多 120 字");
        check(content != null && !content.isBlank() && content.length() <= 500, "正文必填，最多 500 字");
        return new Text(title.strip(), content.strip());
    }

    static String render(String value, Map<String, String> variables) {
        String literal = SLOT.matcher(value).replaceAll("");
        check(!literal.contains("{{") && !literal.contains("}}"), "变量格式应为 {{name}}");
        if (variables == null) return value;
        return SLOT.matcher(value).replaceAll(match -> {
            String replacement = variables.get(match.group(1));
            check(replacement != null && !replacement.isBlank() && replacement.length() <= 500,
                    "请填写有效变量 " + match.group(1));
            return Matcher.quoteReplacement(replacement);
        });
    }

    public Text resolve(Request request) {
        if (request.templateId() == null) return text(request.title(), request.content());
        var doc = get(inbox.owner().tenant(), request.templateId());
        check("template".equals(doc.state()) && Objects.equals(request.templateVersion(), doc.version()), "模板已变更，请重新选择");
        Map<String,String> values = request.variables() == null ? Map.of() : request.variables();
        return text(render(doc.title(), values), render(doc.content(), values));
    }

    @Transactional
    public String save(Document doc) {
        var owner = inbox.writable();
        boolean template = "template".equals(doc.state());
        check(template || "draft".equals(doc.state()), "只能编辑草稿或模板");
        var body = text(doc.title(), doc.content());
        if (template) {
            render(body.title(), null);
            render(body.content(), null);
        } else {
            recipients(owner.tenant(), doc.audience());
        }
        var args = new MapSqlParameterSource("tenant", owner.tenant()).addValue("operator", owner.recipient())
                .addValue("state", doc.state()).addValue("title", body.title()).addValue("content", body.content())
                .addValue("audience", template ? "none" : doc.audience().type())
                .addValue("targets", template ? "" : String.join(",", new LinkedHashSet<>(doc.audience().ids())))
                .addValue("time", now());
        if (doc.id() == null) {
            var holder = new GeneratedKeyHolder();
            sql().update("""
                    INSERT INTO sys_notice_document(tenant_id,state,title,content,audience,targets,updated_by,updated_at)
                    VALUES (:tenant,:state,:title,:content,:audience,:targets,:operator,:time)
                    """, args, holder, new String[]{"id"});
            return Objects.requireNonNull(holder.getKey()).toString();
        }
        check(doc.version() != null, "请提供要编辑的版本号");
        args.addValue("id", key(doc.id())).addValue("version", doc.version());
        changed(sql().update("""
                UPDATE sys_notice_document SET title=:title,content=:content,audience=:audience,targets=:targets,
                    updated_by=:operator,updated_at=:time,version=version+1
                WHERE tenant_id=:tenant AND id=:id AND version=:version AND state=:state
                """, args));
        return doc.id();
    }

    public void remove(String id, int version) {
        changed(jdbc.update("DELETE FROM sys_notice_document WHERE tenant_id=? AND id=? AND version=? AND state IN ('draft','template')",
                inbox.writable().tenant(), key(id), version));
    }

    private static String fingerprint(Set<String> ids) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(String.join(",", ids).getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    public Preview preview(String id, int version) {
        var tenant = inbox.owner().tenant();
        var doc = get(tenant, id);
        check(doc.state().equals("draft") && version == doc.version(), "草稿已变更，请刷新");
        var ids = recipients(tenant, doc.audience());
        return new Preview(ids.size(), fingerprint(ids));
    }

    @Transactional
    public Delivery publish(String id, int version, String fingerprint) {
        check(fingerprint != null && !fingerprint.isBlank(), "请先预览收件人");
        return dispatch(id, version, fingerprint);
    }

    @Override
    @Transactional
    public Delivery send(Request request) {
        var body = resolve(request);
        String id = save(new Document(null, 0, "draft", body.title(), body.content(), request.audience(), null));
        return dispatch(id, 1, null);
    }

    private Delivery dispatch(String id, int version, String expected) {
        var owner = inbox.writable();
        var tenant = owner.tenant();
        var time = now();
        changed(jdbc.update("""
                UPDATE sys_notice_document SET state='published',version=version+1,updated_at=?,updated_by=?,published_by=?
                WHERE tenant_id=? AND id=? AND state='draft' AND version=?
                """, time, owner.recipient(), owner.recipient(), tenant, key(id), version));
        var doc = get(tenant, id);
        var ids = recipients(tenant, doc.audience());
        check(expected == null || fingerprint(ids).equals(expected), "接收人员已变更，请重新确认");
        jdbc.batchUpdate("""
                INSERT INTO sys_inbox_message(tenant_id,recipient_id,notice_id,category,title,content,created_at)
                VALUES (?,?,?,'notice',?,?,?)
                """, ids, 500, (ps, recipient) -> {
            ps.setString(1, tenant);
            ps.setString(2, recipient);
            ps.setLong(3, key(id));
            ps.setString(4, doc.title());
            ps.setString(5, doc.content());
            ps.setObject(6, time);
        });
        streams.changed(tenant, ids);
        return new Delivery(id, ids.size());
    }

    @Transactional
    public void withdraw(String id, int version) {
        var owner = inbox.writable();
        var time = now();
        changed(jdbc.update("""
                UPDATE sys_notice_document SET state='withdrawn',version=version+1,updated_at=?,updated_by=?
                WHERE tenant_id=? AND id=? AND state='published' AND version=?
                """, time, owner.recipient(), owner.tenant(), key(id), version));
        var ids = jdbc.queryForList("SELECT recipient_id FROM sys_inbox_message WHERE tenant_id=? AND notice_id=?",
                String.class, owner.tenant(), key(id));
        jdbc.update("UPDATE sys_inbox_message SET hidden_at=? WHERE tenant_id=? AND notice_id=? AND hidden_at IS NULL",
                time, owner.tenant(), key(id));
        streams.changed(owner.tenant(), Set.copyOf(ids));
    }

    public Stats stats(String id, String filter, int page) {
        var tenant = inbox.owner().tenant();
        String scope = " FROM sys_inbox_message m WHERE m.tenant_id=? AND m.notice_id=?";
        long total = jdbc.queryForObject("SELECT COUNT(*)" + scope, Long.class, tenant, key(id));
        long read = jdbc.queryForObject("SELECT COUNT(m.read_at)" + scope, Long.class, tenant, key(id));
        String condition = switch (filter) {
            case "read" -> " AND m.read_at IS NOT NULL";
            case "unread" -> " AND m.read_at IS NULL";
            default -> "";
        };
        var rows = jdbc.query("""
                SELECT m.recipient_id,CONCAT(COALESCE(u.real_name,''),' (',u.username,')'),m.read_at
                FROM sys_inbox_message m LEFT JOIN sys_user u ON u.id=m.recipient_id AND u.tenant_id=m.tenant_id AND u.deleted='0'
                WHERE m.tenant_id=? AND m.notice_id=?
                """ + condition + " ORDER BY m.id LIMIT 6 OFFSET " + offset(page, 6),
                (rs, i) -> new Reader(rs.getString(1), rs.getString(2),
                        rs.getTimestamp(3) == null ? null : TIME.format(rs.getTimestamp(3).toLocalDateTime())), tenant, key(id));
        return new Stats(total, read, rows);
    }
}
