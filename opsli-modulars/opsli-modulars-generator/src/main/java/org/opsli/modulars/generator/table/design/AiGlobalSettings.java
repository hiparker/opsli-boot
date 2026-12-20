package org.opsli.modulars.generator.table.design;

import org.opsli.common.exception.ServiceException;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.utils.PlatformAccess;
import org.opsli.core.utils.UserUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

import static org.opsli.modulars.generator.table.design.TableDraft.invalid;

/** 平台唯一策略。写入和调用准入均先锁策略行，再锁模型配置。 */
public final class AiGlobalSettings {
    private final JdbcTemplate db;
    private final TransactionTemplate transaction;
    private final ModelCredentials deployment;
    private final LocalDesignModel client;

    AiGlobalSettings(JdbcTemplate db, TransactionTemplate transaction, ModelCredentials deployment, LocalDesignModel client) {
        this.db = db;
        this.transaction = transaction;
        this.deployment = deployment;
        this.client = client;
    }

    record Policy(boolean enabled, ModelCredentials credentials, boolean initialized, int version) {}
    public record View(boolean enabled, List<String> endpoints, boolean restricted, String keyState, int version) {}

    Policy read(boolean lock) {
        return db.queryForObject("SELECT enabled,allowed_endpoints,key_initialized,version FROM gen_ai_global WHERE id=1"
                        + (lock ? " FOR UPDATE" : ""), (r, i) -> {
            boolean enabled = r.getBoolean(1);
            if (r.wasNull()) enabled = client.configured() || deployment.ready();
            return new Policy(enabled, deployment.scoped(r.getString(2)), r.getBoolean(3), r.getInt(4));
        });
    }

    private String admin() {
        var source = PlatformAccess.requirePlatform();
        if (UserUtil.SUPER_ADMIN == null || !UserUtil.SUPER_ADMIN.equals(source.getUsername()))
            throw invalid("仅平台超级管理员可以管理 AI 全局设置");
        return source.getId();
    }

    private String keyState(Policy policy) {
        return deployment.keyState(policy.initialized ||
                db.queryForObject("SELECT COUNT(*) FROM gen_ai_provider", Long.class) > 0);
    }

    public View view() {
        admin();
        var policy = read(false);
        return new View(policy.enabled, policy.credentials.addresses(), deployment.restricted(),
                keyState(policy), policy.version);
    }

    public void save(Map<String, Object> input) {
        String actor = admin();
        if (input.size() != 3 || !(input.get("enabled") instanceof Boolean enabled)
                || !(input.get("endpoints") instanceof List<?> addresses)
                || !(input.get("version") instanceof Integer version) || version < 0)
            throw invalid("请提供开关状态、允许地址和配置版本");
        String endpoints = deployment.validateEndpoints(addresses);
        transaction.executeWithoutResult(tx -> {
            checkVersion(version);
            db.update("UPDATE gen_ai_global SET enabled=?,allowed_endpoints=?,updated_by=?,version=version+1 WHERE id=1",
                    enabled, endpoints, actor);
        });
    }

    public void initializeKey(int version) {
        String actor = admin();
        transaction.executeWithoutResult(tx -> {
            var policy = checkVersion(version);
            if (!"EMPTY".equals(keyState(policy))) throw invalid("已有密钥或密文，请检查持久目录并恢复原主密钥");
            deployment.initializeKey();
            // 初始化密钥不能顺带开启服务，即使运维已经预设了允许地址。
            db.update("UPDATE gen_ai_global SET key_initialized=1,enabled=?,updated_by=?,version=version+1 WHERE id=1",
                    policy.enabled, actor);
        });
    }

    private Policy checkVersion(int version) {
        var current = read(true);
        if (version != current.version) throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
        return current;
    }
}
