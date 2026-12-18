package org.opsli.core.utils;

import org.opsli.api.wrapper.system.dict.DictWrapper;
import org.opsli.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;

/** 生成器创建的业务字典按当前租户解析，不能进入仅按编号区分的共享缓存。 */
@Component
public class TenantDictionary {
    public static final String PREFIX = "tdict_";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate db;

    public TenantDictionary(JdbcTemplate db) {
        this.db = db;
    }

    public record Scope(String tenant, String user) {}
    public record Option(String label, String value) {}

    public static Scope scope() {
        var source = UserUtil.getUserBySource();
        if (source == null) throw new ServiceException(50181, "请先登录");
        String tenant = source.getSwitchTenantId();
        if (tenant == null || tenant.isBlank()) tenant = source.getTenantId();
        if (tenant == null || tenant.isBlank() || source.getId() == null || source.getId().isBlank())
            throw new ServiceException(50181, "无法确认当前租户或用户");
        return new Scope(tenant, source.getId());
    }

    public static List<Option> options(String json) {
        return List.of(JSON.readValue(json, Option[].class));
    }

    public List<DictWrapper> lookup(String code) {
        var result = new ArrayList<DictWrapper>();
        var rows = db.queryForList("SELECT options_json FROM gen_design_dict WHERE tenant_id=? AND type_code=?",
                String.class, scope().tenant(), code);
        for (String row : rows) {
            for (var item : options(row)) {
                var value = new DictWrapper();
                value.setTypeCode(code);
                value.setDictName(item.label());
                value.setDictValue(item.value());
                value.setDictSort(result.size() + 1);
                result.add(value);
            }
        }
        return result;
    }
}
