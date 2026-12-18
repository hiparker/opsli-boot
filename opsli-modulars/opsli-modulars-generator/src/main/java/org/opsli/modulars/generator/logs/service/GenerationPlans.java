package org.opsli.modulars.generator.logs.service;

import org.opsli.common.exception.ServiceException;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.template.service.IGenTemplateService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

@Service
public class GenerationPlans {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String OWNER = " tenant_id=? AND user_id=? ";
    private final JdbcTemplate jdbc;
    private final IGenLogsService logs;
    private final IGenTemplateService templates;

    public GenerationPlans(JdbcTemplate jdbc, IGenLogsService logs, IGenTemplateService templates) {
        this.jdbc = jdbc;
        this.logs = logs;
        this.templates = templates;
    }

    public record Item(String id, String tableName, String subModuleName, String codeTitle, String codeTitleBrief) {}
    public record Config(String tableType, String templateId, String packageName, String moduleName,
                         String authorName, List<Item> tables) {
        BatchSelection validate() {
            if (tables == null || tables.size() < 2 || tables.size() > 10 || tables.stream().anyMatch(java.util.Objects::isNull))
                throw new ServiceException(50165, "每次请选择 2 至 10 张表");
            var selection = new BatchSelection(tables.stream()
                    .map(t -> new BatchSelection.Table(t.id(), t.tableName(), tableType)).toList());
            selection.ids();
            new GenerationBatch(tables.stream().map(t -> new GenerationBatch.Config(t.id(), null, null,
                    tableType, templateId, packageName, moduleName, t.subModuleName(), authorName,
                    t.codeTitle(), t.codeTitleBrief())).toList(), null).models(false);
            return selection;
        }
    }
    public record Plan(String id, Integer version, String name, Config config) {}

    public List<Plan> list() {
        return jdbc.query("SELECT id,version,name,config FROM gen_code_plan WHERE " + OWNER + "ORDER BY name",
                (rs, i) -> new Plan(rs.getString(1), rs.getInt(2), rs.getString(3),
                        JSON.readValue(rs.getString(4), Config.class)), UserUtil.getTenantId(), UserUtil.getUser().getId());
    }

    public Plan save(Plan plan) {
        if (plan.name() == null || plan.name().isBlank() || plan.name().strip().length() > 50 || plan.config() == null)
            throw new ServiceException(50172, "请填写方案配置及 1 至 50 个字符的方案名称");
        if ((plan.id() == null) != (plan.version() == null) || plan.version() != null && plan.version() < 0)
            throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
        var config = plan.config();
        var selection = config.validate();
        var template = templates.get(config.templateId());
        if (template == null || !config.tableType().equals(template.getTableType()))
            throw new ServiceException(50162, "模板不可用，请重新选择");
        logs.batchDefaults(selection);
        var name = plan.name().strip();
        var data = JSON.writeValueAsString(config);
        var tenant = UserUtil.getTenantId();
        var user = UserUtil.getUser().getId();
        try {
            if (plan.id() == null) {
                var id = UUID.randomUUID().toString();
                jdbc.update("INSERT INTO gen_code_plan (id,tenant_id,user_id,name,config) VALUES (?,?,?,?,?)",
                        id, tenant, user, name, data);
                return new Plan(id, 0, name, config);
            }
            check(jdbc.update("UPDATE gen_code_plan SET name=?,config=?,version=version+1 WHERE " + OWNER
                    + "AND id=? AND version=?", name, data, tenant, user, plan.id(), plan.version()));
            return new Plan(plan.id(), plan.version() + 1, name, config);
        } catch (DuplicateKeyException e) {
            throw new ServiceException(50173, "已有同名生成方案，请换一个名称");
        }
    }

    public void delete(String id, int version) {
        check(jdbc.update("DELETE FROM gen_code_plan WHERE " + OWNER + "AND id=? AND version=?",
                UserUtil.getTenantId(), UserUtil.getUser().getId(), id, version));
    }

    private static void check(int affected) {
        if (affected != 1) throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
    }
}
