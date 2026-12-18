package org.opsli.modulars.generator.logs.service;

import javax.lang.model.SourceVersion;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.template.service.IGenTemplateService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class GenerationPresets {
    public record Preset(String id, Integer version, String name, String tableType, String packageName,
                         String moduleName, String authorName, String templateId) {}
    private static final String OWNER = " tenant_id=? AND user_id=? AND table_type=? ";
    private final JdbcTemplate jdbc;
    private final IGenTemplateService templates;

    public GenerationPresets(JdbcTemplate jdbc, IGenTemplateService templates) {
        this.jdbc = jdbc;
        this.templates = templates;
    }

    public List<Preset> list(String tableType) {
        return jdbc.query("SELECT id,version,name,table_type,package_name,module_name,author_name,template_id "
                + "FROM gen_code_preset WHERE " + OWNER + "ORDER BY name",
                (rs, i) -> new Preset(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8)),
                UserUtil.getTenantId(), UserUtil.getUser().getId(), tableType);
    }

    static void checkCommon(String pkg, String module, String author, String templateId, String type) {
        if (pkg == null || pkg.length() > 255 || !SourceVersion.isName(pkg)
                || !pkg.matches("[a-zA-Z]\\w*(\\.[a-zA-Z]\\w*)*")
                || module == null || !module.matches("[a-zA-Z]{1,40}")
                || !SourceVersion.isName(module.toLowerCase(Locale.ROOT))
                || author == null || !author.matches("[一-龥a-zA-Z0-9_]{1,64}")
                || templateId == null || templateId.isBlank() || templateId.length() > 19
                || type == null || type.isBlank() || type.length() > 30) {
            throw new ServiceException(50160, "请检查包路径、模块名、作者及模板");
        }
    }

    public void save(Preset preset) {
        checkCommon(preset.packageName(), preset.moduleName(), preset.authorName(), preset.templateId(), preset.tableType());
        if (preset.name() == null || preset.name().isBlank() || preset.name().length() > 50)
            throw new ServiceException(50161, "预设名应为 1 至 50 个字符");
        var template = templates.get(preset.templateId());
        if (template == null || !preset.tableType().equals(template.getTableType()))
            throw new ServiceException(50162, "模板不可用，请重新选择");
        var tenant = UserUtil.getTenantId();
        var user = UserUtil.getUser().getId();
        try {
            if (preset.id() == null) {
                jdbc.update("INSERT INTO gen_code_preset (id,tenant_id,user_id,table_type,name,package_name,"
                                + "module_name,author_name,template_id) VALUES (?,?,?,?,?,?,?,?,?)",
                        UUID.randomUUID().toString(), tenant, user, preset.tableType(), preset.name().strip(),
                        preset.packageName(), preset.moduleName(), preset.authorName(), preset.templateId());
            } else {
                checkCount(jdbc.update("UPDATE gen_code_preset SET name=?,package_name=?,module_name=?,"
                                + "author_name=?,template_id=?,version=version+1 WHERE " + OWNER + "AND id=? AND version=?",
                        preset.name().strip(), preset.packageName(), preset.moduleName(), preset.authorName(),
                        preset.templateId(), tenant, user, preset.tableType(), preset.id(), preset.version()));
            }
        } catch (DuplicateKeyException e) {
            throw new ServiceException(50163, "已有同名预设，请换一个名称");
        }
    }

    public void delete(String tableType, String id, int version) {
        checkCount(jdbc.update("DELETE FROM gen_code_preset WHERE " + OWNER + "AND id=? AND version=?",
                UserUtil.getTenantId(), UserUtil.getUser().getId(), tableType, id, version));
    }

    private static void checkCount(int count) {
        if (count != 1) throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
    }
}
