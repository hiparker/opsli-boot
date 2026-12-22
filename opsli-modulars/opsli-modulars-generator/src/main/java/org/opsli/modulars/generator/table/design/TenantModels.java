package org.opsli.modulars.generator.table.design;

import org.opsli.common.exception.ServiceException;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.utils.PlatformAccess;
import org.opsli.core.utils.TenantUtil;
import org.opsli.core.utils.TenantDictionary;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import static org.opsli.modulars.generator.table.design.TableDraft.invalid;

@Service
public class TenantModels {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String CONFIG = "SELECT model_name,enabled,timeout_seconds,daily_limit,version FROM gen_ai_setting WHERE tenant_id=?";
    private static final String PERIOD = " FROM gen_ai_call WHERE tenant_id=? AND started_at>=? AND started_at<? ";
    private final LocalDesignModel client;
    private final AiGlobalSettings global;
    private final JdbcTemplate db;
    private final TransactionTemplate transaction;
    private final Semaphore slots = new Semaphore(2);

    public TenantModels(LocalDesignModel client, JdbcTemplate db, ModelCredentials credentials) {
        this.client = client;
        this.db = db;
        transaction = new TransactionTemplate(new DataSourceTransactionManager(Objects.requireNonNull(db.getDataSource())));
        global = new AiGlobalSettings(db, transaction, credentials, client);
    }

    public AiGlobalSettings globalSettings() { return global; }

    private record Actor(String tenant, String user) {
        static Actor current() {
            // 沿用平台原有的存储键和密文绑定，不读取、复制或重签其他租户的数据。
            return new Actor(TenantUtil.SUPER_ADMIN_TENANT_ID, PlatformAccess.requirePlatform().getId());
        }
    }

    public record Setting(String model, boolean enabled, int timeoutSeconds, int dailyLimit, int version) {}
    public record Configuration(Setting setting, List<String> models, boolean configured, long usedToday,
                                boolean customReady, String endpoint, boolean keyConfigured, boolean permitted, boolean globalEnabled,
                                boolean keyNeedsUpdate, boolean keyless) {}
    public record Capabilities(boolean localModel, boolean remoteModel, String host, String model, int version,
                               boolean relations, boolean saveRelations) {}
    private record Provider(String endpoint, String sealed) {
        @Override public String toString() { return "[provider]"; }
    }
    public record TestResult(String model, long elapsedMs, Long tokens) {}
    public record Summary(long calls, long success, long failed, long tests, Long tokens, long reported) {}
    public record Call(String time, String operator, String model, String purpose, String outcome, Long elapsedMs,
                       Long promptTokens, Long completionTokens, Long totalTokens) {}
    public record History(Summary summary, List<Call> rows, int page) {}

    private Setting defaults() {
        String name = client.defaultModel();
        return new Setting(name, !name.isEmpty(), 20, 100, 0);
    }

    private Setting read(String tenant, boolean lock) {
        var rows = db.query(CONFIG + (lock ? " FOR UPDATE" : ""), (r, i) ->
                new Setting(r.getString(1), r.getBoolean(2), r.getInt(3), r.getInt(4), r.getInt(5)), tenant);
        return rows.isEmpty() ? defaults() : rows.getFirst();
    }

    private long used(String tenant, LocalDate day) {
        return db.queryForObject("SELECT COUNT(*)" + PERIOD, Long.class,
                tenant, day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    }

    private Provider provider(String tenant) {
        var rows = db.query("SELECT endpoint,sealed_key FROM gen_ai_provider WHERE tenant_id=?",
                (r, i) -> new Provider(r.getString(1), r.getString(2)), tenant);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public Configuration configuration() {
        String tenant = Actor.current().tenant;
        return transaction.execute(status -> {
            var policy = global.read(false);
            var credentials = policy.credentials();
            Setting setting = read(tenant, false);
            Provider provider = provider(tenant);
            boolean permitted = provider != null && credentials.allowed(provider.endpoint);
            boolean keyNeedsUpdate = false, keyless = false;
            if (permitted) {
                try {
                    keyless = credentials.open(tenant, provider.endpoint, provider.sealed).isEmpty();
                } catch (ServiceException unreadable) {
                    keyNeedsUpdate = true;
                }
            }
            return new Configuration(setting, client.models(), client.configured(), used(tenant, LocalDate.now(ZONE)),
                    credentials.ready(), provider == null ? "" : provider.endpoint, provider != null,
                    permitted, policy.enabled(), keyNeedsUpdate, keyless);
        });
    }

    Capabilities capabilities() {
        return capabilities(Actor.current().tenant);
    }

    public record FilterStatus(boolean enabled, boolean remote, int version) {}

    public FilterStatus filterStatus() {
        var state = capabilities(TenantUtil.SUPER_ADMIN_TENANT_ID);
        return new FilterStatus(state.localModel || state.remoteModel, state.remoteModel, state.version);
    }

    /** 业务筛选只返回可用性和面向用户的原因，不下发平台模型或服务信息。 */
    public record FilterAvailability(boolean enabled, boolean remote, int version, String reason) {}

    public FilterAvailability filterAvailability() {
        String tenant = TenantUtil.SUPER_ADMIN_TENANT_ID;
        return transaction.execute(status -> {
            var policy = global.read(false);
            var setting = read(tenant, false);
            var provider = provider(tenant);
            String reason = unavailableReason(policy, setting, provider);
            // 这里只做只读预检，实际调用仍在锁内复核并占用额度。
            if (reason == null && used(tenant, LocalDate.now(ZONE)) >= setting.dailyLimit)
                reason = "平台今日 AI 调用额度已用完，北京时间零点重置";
            return new FilterAvailability(reason == null, reason == null && provider != null, setting.version, reason);
        });
    }

    private String unavailableReason(AiGlobalSettings.Policy policy, Setting setting, Provider provider) {
        if (!policy.enabled()) return "平台已关闭 AI 服务";
        if (setting.model == null || setting.model.isBlank()) return "平台尚未配置可用模型";
        if (!setting.enabled) return "平台尚未启用模型调用";
        if (provider == null) {
            if (!client.configured() || !client.models().contains(setting.model))
                return "平台当前选择的模型不可用，请联系管理员检查配置";
        } else if (!policy.credentials().allowed(provider.endpoint)) {
            return policy.credentials().permitsEndpoint(provider.endpoint)
                    ? "模型加密密钥不可用，请联系管理员"
                    : "平台未允许当前模型服务地址，请联系管理员";
        }
        return null;
    }

    private Capabilities capabilities(String tenant) {
        return transaction.execute(status -> {
            var policy = global.read(false);
            Setting setting = read(tenant, false);
            Provider provider = provider(tenant);
            boolean available = unavailableReason(policy, setting, provider) == null;
            boolean remote = available && provider != null;
            return new Capabilities(available && !remote, remote, remote ? URI.create(provider.endpoint).getAuthority() : "",
                    available ? setting.model : "", setting.version, true, true);
        });
    }

    boolean available() {
        return capabilities().localModel();
    }

    // 首次使用继承第一轮的服务器配置；唯一键保证多实例同时初始化只产生一行。
    private void initialize(Actor actor) {
        var setting = defaults();
        try {
            db.update("""
                    INSERT INTO gen_ai_setting(tenant_id,model_name,enabled,timeout_seconds,daily_limit,version,updated_by)
                    VALUES(?,?,?,?,?,0,?)
                    """, actor.tenant, setting.model, setting.enabled, setting.timeoutSeconds, setting.dailyLimit, actor.user);
        } catch (DuplicateKeyException alreadyInitialized) {
            // 由后续带版本条件的更新或行锁读取现有配置
        }
    }

    public static Setting parse(Map<?, ?> input) {
        if (input.size() != 5 || !(input.get("model") instanceof String model)
                || !(input.get("enabled") instanceof Boolean enabled)
                || !(input.get("timeoutSeconds") instanceof Integer seconds)
                || !(input.get("dailyLimit") instanceof Integer limit)
                || !(input.get("version") instanceof Integer version) || version < 0)
            throw invalid("请核对模型配置和版本");
        return new Setting(model, enabled, seconds, limit, version);
    }

    public static int testVersion(Map<String, Object> input) {
        if (input.size() != 1 || !(input.get("version") instanceof Integer version) || version < 0)
            throw invalid("请提供已保存的配置版本");
        return version;
    }

    public void save(Setting next) {
        if (next == null || next.model == null || !client.models().contains(next.model)
                || next.enabled && !client.configured()) throw invalid("请选择服务端允许的本机模型");
        persist(next, null, null, false);
    }

    public void saveCustom(Map<?, ?> input) {
        if (input.size() != 7 || !(input.get("endpoint") instanceof String url)
                || !(input.get("apiKey") instanceof String secret))
            throw invalid("请核对服务地址和 API Key");
        var fields = new java.util.HashMap<>(input);
        fields.remove("endpoint");
        fields.remove("apiKey");
        Setting next = parse(fields);
        if (!next.model.matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}")) throw invalid("模型名称格式有误");
        persist(next, url.strip(), secret, false);
    }

    public void removeCustom(int version) {
        var previous = read(Actor.current().tenant, false);
        persist(new Setting(client.defaultModel(), false, previous.timeoutSeconds, previous.dailyLimit, version),
                null, null, true);
    }

    private void persist(Setting next, String address, String secret, boolean remove) {
        if (next.timeoutSeconds < 1 || next.timeoutSeconds > 20 || next.dailyLimit < 1 || next.dailyLimit > 10000)
            throw invalid("超时须为 1 至 20 秒，每日额度须为 1 至 10000 次");
        var actor = Actor.current();
        transaction.executeWithoutResult(status -> {
            var credentials = global.read(true).credentials();
            String endpoint = address == null ? null : credentials.endpoint(address);
            if (next.version == 0) initialize(actor);
            if (db.update("""
                    UPDATE gen_ai_setting SET model_name=?,enabled=?,timeout_seconds=?,daily_limit=?,updated_by=?,version=version+1
                    WHERE tenant_id=? AND version=?
                    """, next.model, next.enabled, next.timeoutSeconds, next.dailyLimit, actor.user, actor.tenant, next.version) != 1)
                throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
            Provider previous = provider(actor.tenant);
            if (remove) {
                if (previous == null) throw invalid("平台没有自定义服务");
                db.update("DELETE FROM gen_ai_provider WHERE tenant_id=?", actor.tenant);
            } else if (endpoint == null) {
                if (previous != null) throw invalid("请先移除自定义服务");
            } else if (secret.isEmpty() && !(ModelCredentials.localHttp(endpoint)
                    && (previous == null || !endpoint.equals(previous.endpoint)))) {
                if (previous == null || !endpoint.equals(previous.endpoint))
                    throw invalid("首次配置或更换服务地址时须输入 API Key");
                if (next.enabled) credentials.open(actor.tenant, endpoint, previous.sealed);
            } else {
                String sealed = credentials.seal(actor.tenant, endpoint, secret);
                if (previous == null)
                    db.update("INSERT INTO gen_ai_provider(tenant_id,endpoint,sealed_key) VALUES(?,?,?)",
                            actor.tenant, endpoint, sealed);
                else
                    db.update("UPDATE gen_ai_provider SET endpoint=?,sealed_key=? WHERE tenant_id=?",
                            endpoint, sealed, actor.tenant);
            }
        });
    }

    private enum Destination { LOCAL, REMOTE, CONNECTION_TEST }

    public TableDraft generate(String description) {
        return invoke(description, Destination.LOCAL, null, null).reply.draft();
    }

    TableDraft generateRemote(String description, int version) {
        return invoke(description, Destination.REMOTE, version, null).reply.draft();
    }

    TableDraft revise(String instruction, TableDraft base, int version, boolean remote) {
        return invoke(instruction, remote ? Destination.REMOTE : Destination.LOCAL, version, base).reply.draft();
    }

    public TestResult test(int version) {
        var result = invoke("虚构设备管理，包含设备名称、采购日期", Destination.CONNECTION_TEST, version, null);
        return new TestResult(result.model, result.elapsedMs, result.reply.usage().total());
    }

    private record Target(Setting setting, URI endpoint, String secret) {
        @Override public String toString() { return "[target]"; }
    }

    private record Invocation(String model, long elapsedMs, LocalDesignModel.Reply reply) {}

    private Invocation invoke(String description, Destination expected, Integer version, TableDraft base) {
        return invoke(description, expected, version, base, false);
    }

    TableDraft design(String description, Integer version, boolean remote) {
        return invoke(description, remote ? Destination.REMOTE : Destination.LOCAL, version, null, true).reply.draft();
    }

    private Invocation invoke(String description, Destination expected, Integer version,
                              TableDraft base, boolean relations) {
        return invoke(description, expected, version, base, relations, null);
    }

    public Map<String, String> matchHeaders(int version, boolean remote, HeaderMapping mapping) {
        var values = invoke(mapping.input(), remote ? Destination.REMOTE : Destination.LOCAL, version, null, false,
                mapping).reply.filters();
        var headers = new java.util.LinkedHashMap<String, String>();
        values.forEach((key, value) -> headers.put(key, String.class.cast(value)));
        return headers;
    }

    public Map<String, ?> filter(String text, int version, boolean remote, FilterSchema schema) {
        return invoke(schema.input(text), remote ? Destination.REMOTE : Destination.LOCAL, version, null, false,
                schema).reply.filters();
    }

    private Invocation invoke(String description, Destination expected, Integer version,
                              TableDraft base, boolean relations, ModelConversion schema) {
        return invoke(description, expected, version, base, relations, schema, UUID.randomUUID().toString());
    }

    public Map<String, ?> analyze(String text, int version, boolean remote, AnalysisSchema schema, String requestId) {
        return question(text, version, remote, schema, requestId);
    }

    public Map<String, ?> ask(String text, int version, boolean remote, AssistantSchema schema, String requestId) {
        return question(schema.input(text), version, remote, schema, requestId);
    }

    private Map<String, ?> question(String text, int version, boolean remote, ModelConversion schema, String requestId) {
        // 同一租户、操作者和提问在调用模型前以调用记录主键去重。
        var scope = TenantDictionary.scope();
        String key = TableDraft.JSON.writeValueAsString(List.of("analysis", scope.tenant(), scope.user(), requestId));
        var id = UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        try {
            return invoke(text, remote ? Destination.REMOTE : Destination.LOCAL, version, null, false, schema, id).reply.filters();
        } catch (DuplicateKeyException duplicate) {
            throw invalid("该提问已提交，请勿重复发送");
        }
    }

    private Invocation invoke(String description, Destination expected, Integer version,
                              TableDraft base, boolean relations, ModelConversion schema, String id) {
        boolean test = expected == Destination.CONNECTION_TEST;
        var actor = schema == null ? Actor.current()
                : new Actor(TenantUtil.SUPER_ADMIN_TENANT_ID, TenantDictionary.scope().user());
        var initial = global.read(false);
        if (!initial.enabled()) throw invalid("AI 全局开关已关闭，无法调用模型");
        if (!client.configured() && !initial.credentials().ready()) throw invalid("模型服务未配置");
        if (!slots.tryAcquire()) throw invalid("模型繁忙，请稍后重试");
        try {
            // 在锁外初始化，避免并发插入相同主键后锁升级。网络调用不持有数据库连接。
            if (db.queryForObject("SELECT COUNT(*) FROM gen_ai_setting WHERE tenant_id=?", Integer.class, actor.tenant) == 0) {
                if (version != null && version != 0)
                    throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
                if (!client.configured() || client.defaultModel().isEmpty()) throw invalid("平台尚未选择本机模型");
                initialize(actor);
            }
            var candidate = provider(actor.tenant);
            if (candidate != null && initial.credentials().allowed(candidate.endpoint))
                initial.credentials().checkDestination(candidate.endpoint);
            Target target = transaction.execute(status -> {
                var policy = global.read(true);
                if (!policy.enabled()) throw invalid("AI 全局开关已关闭，无法调用模型");
                if (policy.version() != initial.version()) throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
                var credentials = policy.credentials();
                var current = read(actor.tenant, true);
                if (version != null && version != current.version)
                    throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
                var provider = provider(actor.tenant);
                if (!Objects.equals(provider, candidate)) throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
                if (!test && (expected == Destination.REMOTE) != (provider != null))
                    throw invalid("模型服务已变更，请重新打开助手确认发送目标");
                if (!test && !current.enabled) throw invalid("平台未启用模型，请联系管理员在模型管理中启用");
                if (provider == null && (!client.configured() || !client.models().contains(current.model)))
                    throw invalid("请先配置可用的本机模型");
                Target destination = provider == null ? new Target(current, null, null)
                        : new Target(current, URI.create(credentials.endpoint(provider.endpoint)),
                                credentials.open(actor.tenant, provider.endpoint, provider.sealed));
                var now = LocalDateTime.now(ZONE);
                if (used(actor.tenant, now.toLocalDate()) >= current.dailyLimit)
                    throw invalid("平台今日模型调用额度已用完，请明日再试或联系管理员");
                db.update("""
                        INSERT INTO gen_ai_call(id,tenant_id,user_id,model_name,purpose,outcome,started_at)
                        VALUES(?,?,?,?,?,'PENDING',?)
                        """, id, actor.tenant, actor.user, current.model, test ? "TEST" : schema != null ? schema.purpose() : "DESIGN", now);
                return destination;
            });
            var setting = target.setting;
            long start = System.nanoTime();
            LocalDesignModel.Reply reply;
            try {
                if (schema != null) {
                    reply = client.filter(target.endpoint, target.secret, setting.model, setting.timeoutSeconds, description, schema);
                } else if (base != null) {
                    reply = client.revise(target.endpoint, target.secret, setting.model, setting.timeoutSeconds, description, base);
                } else if (relations) {
                    reply = client.design(target.endpoint, target.secret, setting.model, setting.timeoutSeconds, description);
                } else {
                    reply = target.endpoint == null ? client.invoke(setting.model, setting.timeoutSeconds, description)
                            : client.request(target.endpoint, target.secret, setting.model, setting.timeoutSeconds, description);
                }
            } catch (RuntimeException unexpected) {
                reply = LocalDesignModel.Reply.failure(LocalDesignModel.Outcome.UNAVAILABLE);
            }
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            var usage = reply.usage();
            if (db.update("""
                    UPDATE gen_ai_call SET outcome=?,elapsed_ms=?,prompt_tokens=?,completion_tokens=?,total_tokens=?
                    WHERE tenant_id=? AND id=?
                    """, reply.outcome().name(), elapsed, usage.prompt(), usage.completion(), usage.total(), actor.tenant, id) != 1)
                throw invalid("调用结果未能归档，请检查调用记录");
            if (schema != null && reply.outcome() == LocalDesignModel.Outcome.INVALID)
                throw invalid(schema.failure());
            if (reply.outcome() != LocalDesignModel.Outcome.SUCCESS) throw invalid(reply.outcome().message);
            return new Invocation(setting.model, elapsed, reply);
        } finally {
            slots.release();
        }
    }

    public record UsageGroup(String purpose, Summary summary) {}

    private static final String COUNTS = """
            COUNT(*), SUM(CASE WHEN outcome='SUCCESS' THEN 1 ELSE 0 END),
            SUM(CASE WHEN outcome NOT IN ('SUCCESS','PENDING') THEN 1 ELSE 0 END),
            SUM(CASE WHEN purpose='TEST' THEN 1 ELSE 0 END), SUM(total_tokens), COUNT(total_tokens)
            """;

    private static Summary counts(java.sql.ResultSet row) throws java.sql.SQLException {
        return new Summary(row.getLong(1), row.getLong(2), row.getLong(3), row.getLong(4),
                row.getObject(5) == null ? null : row.getLong(5), row.getLong(6));
    }

    private static List<Object> period(int days) {
        String tenant = Actor.current().tenant;
        if (days != 1 && days != 7 && days != 30) throw invalid("无效的统计周期");
        var until = LocalDate.now(ZONE).plusDays(1).atStartOfDay();
        return new ArrayList<>(List.of(tenant, until.minusDays(days), until));
    }

    // 只返回各用途汇总，不读取明细或凭据。未上报 Token 的调用仍计入次数。
    public List<UsageGroup> usage(int days) {
        return db.query("SELECT " + COUNTS + ", purpose" + PERIOD + "GROUP BY purpose ORDER BY purpose",
                (r, i) -> new UsageGroup(r.getString(7), counts(r)), period(days).toArray());
    }

    public History history(int days, int page) {
        return history(days, page, "", "");
    }

    public History history(int days, int page, String purpose, String result) {
        var args = period(days);
        if (page < 1 || page > 100000) throw invalid("无效的页码");
        String where = PERIOD;
        if (!purpose.isEmpty()) {
            if (!List.of("TEST", "DESIGN", "FILTER", "IMPORT", "ANALYSIS", "ASSISTANT").contains(purpose)) throw invalid("无效的调用用途");
            where += "AND purpose=? ";
            args.add(purpose);
        }
        where += switch (result) {
            case "" -> "";
            case "SUCCESS" -> "AND outcome='SUCCESS' ";
            case "FAILED" -> "AND outcome NOT IN ('SUCCESS','PENDING') ";
            case "PENDING" -> "AND outcome='PENDING' ";
            default -> throw invalid("无效的调用结果");
        };
        String filter = where;
        return transaction.execute(status -> {
            var summary = db.queryForObject("SELECT " + COUNTS + filter, (r, i) -> counts(r), args.toArray());
            args.add((page - 1) * 10);
            var rows = db.query("""
                    SELECT started_at,user_id,model_name,purpose,outcome,elapsed_ms,prompt_tokens,completion_tokens,total_tokens
                    """ + filter + "ORDER BY started_at DESC,id DESC LIMIT 10 OFFSET ?", (r, i) ->
                    new Call(r.getTimestamp(1).toLocalDateTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                            r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getObject(6, Long.class),
                            r.getObject(7, Long.class), r.getObject(8, Long.class), r.getObject(9, Long.class)),
                    args.toArray());
            return new History(summary, rows, page);
        });
    }
}
