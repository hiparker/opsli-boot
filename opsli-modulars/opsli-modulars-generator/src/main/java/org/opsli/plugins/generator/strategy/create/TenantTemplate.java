package org.opsli.plugins.generator.strategy.create;

import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;

import java.util.List;
import java.util.Set;

/** 以持久化的表结构为准，预览、增量和批量生成使用同一个判断。 */
final class TenantTemplate {
    private TenantTemplate() {}

    private static final Set<String> REACT = Set.of("2050101000000000100", "2050101000000000200");
    private static final String SERVICE = "org.opsli.core.base.service.impl.TenantCrudServiceImpl";

    static boolean enabled(GenBuilderModel data) {
        var columns = data.getModel().getColumnList().stream()
                .filter(c -> "tenant_id".equalsIgnoreCase(c.getFieldName())).toList();
        if (columns.isEmpty()) return false;
        var field = columns.getFirst();
        if (columns.size() != 1 || !"tenant_id".equals(field.getFieldName()) || "1".equals(field.getIzPk())
                || !Set.of("bigint", "varchar", "char").contains(String.valueOf(field.getFieldType()).toLowerCase(java.util.Locale.ROOT)))
            throw new ServiceException(50149, "租户字段须为独立的 tenant_id 列，类型为 bigint、varchar 或 char");
        field.setJavaType("String");
        field.setIzShowForm("0");
        field.setIzShowList("0");
        field.setQueryType("");
        return true;
    }

    static boolean validate(GenBuilderModel data) {
        boolean tenant = enabled(data);
        if (data.getChild() != null && enabled(data.getChild()) != tenant)
            throw new ServiceException(50149, "主表与子表多租户设置不一致，请统一配置 tenant_id");
        if (tenant && !REACT.contains(data.getTemplateId()))
            throw new ServiceException(50149, "多租户业务代码请选择内置 React 表单模板");
        return tenant;
    }

    static void apply(GenBuilderModel data, List<CodePreview.Source> files) {
        String name = data.getModel().getTableHumpName();
        int updated = 0;
        for (int i = 0; i < files.size(); i++) {
            var file = files.get(i);
            var code = file.content();
            if (file.path().endsWith("/" + name + ".java") && code.contains(" extends BaseEntity {")
                    && code.contains("private String tenantId;")) {
                code = code.replace(" extends BaseEntity {", " extends BaseEntity implements " + SERVICE + ".Owned {")
                        .replace("private String tenantId;", "@com.fasterxml.jackson.annotation.JsonIgnore\n"
                                + "    @TableField(updateStrategy = FieldStrategy.NEVER)\n    private String tenantId;");
            } else if (file.path().endsWith("/" + name + "ServiceImpl.java")
                    && code.contains(" extends CrudServiceImpl<")) {
                code = code.replace("org.opsli.core.base.service.impl.CrudServiceImpl;", SERVICE + ";")
                        .replace(" extends CrudServiceImpl<", " extends TenantCrudServiceImpl<");
            } else continue;
            files.set(i, new CodePreview.Source(file.path(), code));
            updated++;
        }
        if (updated != 2) throw new ServiceException(50149, "未能生成租户保护，请检查内置实体和服务模板");
    }
}
