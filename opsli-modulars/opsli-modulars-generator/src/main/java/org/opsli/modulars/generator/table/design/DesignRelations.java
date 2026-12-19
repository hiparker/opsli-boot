package org.opsli.modulars.generator.table.design;

import org.opsli.core.utils.DictUtil;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.opsli.modulars.generator.table.design.TableDraft.invalid;

/** 保存生成器元数据，不操作业务表，不写生成历史。 */
@Service
public class DesignRelations {
    private final JdbcTemplate db;
    private final IGenTableService tables;

    public DesignRelations(JdbcTemplate db, @Lazy IGenTableService tables) {
        this.db = db;
        this.tables = tables;
    }

    public record Definition(String id, String tableName, String comments, String tableType) {}
    public record Saved(Definition main, Definition detail, String foreignKey) {}
    public record Link(String childTableId, String foreignKey) {}

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.REPEATABLE_READ)
    public Saved save(TableDraft draft) {
        return save(draft, false);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.REPEATABLE_READ)
    public Saved save(TableDraft draft, boolean multiTenant) {
        draft.validate();
        var detail = draft.detail();
        if (detail == null) throw invalid("请提供主表、子表和关联字段");
        Stream.concat(draft.fields().stream(), detail.fields().stream()).map(TableDraft.Field::dictionary)
                .filter(code -> !code.isEmpty()).distinct().forEach(code -> {
                    var options = DictUtil.getDictList(code);
                    if (options == null || options.isEmpty()) throw invalid("字典不可用，请重新匹配或清空编号");
                });
        // gen_table 的表名只有普通索引。按固定顺序锁定名称范围，避免并发确认生成两组同名定义。
        for (String name : Stream.of(draft.tableName(), detail.tableName()).sorted().toList()) {
            if (!db.queryForList("SELECT id FROM gen_table WHERE table_name=? FOR UPDATE", name).isEmpty())
                throw invalid((name.equals(draft.tableName()) ? "主表" : "子表") + "名已存在，请更换或刷新列表");
        }
        var main = insert(draft.tableName(), draft.comments(), draft.fields(), null, multiTenant);
        var child = insert(detail.tableName(), detail.comments(), detail.fields(), detail.foreignKey(), multiTenant);
        if (db.update("INSERT INTO gen_design_relation(table_id,child_table_id,foreign_key_name) VALUES(?,?,?)",
                main.id(), child.id(), detail.foreignKey()) != 1) throw invalid("关联保存失败");
        return new Saved(main, child, detail.foreignKey());
    }

    public Link find(String tableId) {
        if (tableId == null || !tableId.matches("[1-9][0-9]{0,18}")) throw invalid("无效的主表编号");
        return db.query("SELECT child_table_id,foreign_key_name FROM gen_design_relation WHERE table_id=?",
                (rs, n) -> new Link(rs.getString(1), rs.getString(2)), tableId)
                .stream().findFirst().orElse(null);
    }

    // 表定义沿用生成器的共享范围。任一端被删除时一并清除对应默认关联。
    public void remove(String... ids) {
        if (ids.length == 0) return;
        new NamedParameterJdbcTemplate(db).update(
                "DELETE FROM gen_design_relation WHERE table_id IN (:ids) OR child_table_id IN (:ids)",
                Map.of("ids", List.of(ids)));
    }

    private Definition insert(String name, String comments, List<TableDraft.Field> fields, String foreignKey, boolean multiTenant) {
        var table = new GenTableAndColumnModel();
        table.setTableName(name);
        table.setComments(comments);
        table.setJdbcType("mysql");
        table.setTableType("0");
        var columns = new ArrayList<GenTableColumnModel>();
        columns.add(column("id", "主键", "bigint", 19, "String"));
        columns.add(column("create_by", "创建人", "bigint", 19, "String"));
        columns.add(column("create_time", "创建时间", "datetime", 19, "Date"));
        columns.add(column("update_by", "修改人", "bigint", 19, "String"));
        columns.add(column("update_time", "修改时间", "datetime", 19, "Date"));
        columns.add(column("version", "版本", "int", 1, "Integer"));
        columns.add(column("deleted", "删除标识", "char", 1, "String"));
        if (multiTenant) columns.add(column("tenant_id", "租户编号", "bigint", 19, "String"));
        if (foreignKey != null) columns.add(column(foreignKey, "主表编号", "bigint", 19, "String"));
        for (var field : fields) columns.add(business(field));
        for (int i = 0; i < columns.size(); i++) columns.get(i).setSort(i);
        table.setColumnList(columns);
        tables.insertAny(table);
        if (table.getId() == null || table.getId().isBlank()) throw invalid("表定义保存失败");
        return new Definition(table.getId(), name, comments, "0");
    }

    private static GenTableColumnModel column(String name, String label, String type, int length, String javaType) {
        var column = new GenTableColumnModel();
        column.setFieldName(name);
        column.setFieldComments(label);
        column.setFieldType(type);
        column.setFieldLength(length);
        column.setJavaType(javaType);
        column.setIzPk("id".equals(name) ? "1" : "0");
        column.setIzNotNull("1");
        column.setIzShowList("0");
        column.setIzShowForm("0");
        return column;
    }

    // 与单表向导的 wizardValues 对齐。只接收业务属性，字典选项不入列定义。
    private static GenTableColumnModel business(TableDraft.Field f) {
        var c = switch (f.type()) {
            case "varchar" -> column(f.name(), f.label(), f.type(), 100, "String");
            case "text" -> column(f.name(), f.label(), f.type(), 0, "String");
            case "int" -> column(f.name(), f.label(), f.type(), 11, "Integer");
            case "decimal" -> column(f.name(), f.label(), f.type(), 10, "BigDecimal");
            case "date", "datetime" -> column(f.name(), f.label(), f.type(), 0, "Date");
            default -> throw invalid("不支持的字段类型");
        };
        if ("decimal".equals(f.type())) c.setFieldPrecision(2);
        c.setIzNotNull(f.required() ? "1" : "0");
        c.setIzShowList(f.inList() ? "1" : "0");
        c.setIzShowForm(f.inForm() ? "1" : "0");
        c.setDictTypeCode(f.dictionary());
        c.setShowType(switch (f.type()) {
            case "text" -> "1";
            case "datetime" -> "3";
            case "date" -> "4";
            default -> f.dictionary().isEmpty() ? "0" : "2";
        });
        c.setQueryType(!f.query() ? "" : switch (c.getJavaType()) {
            case "Date" -> "RANGE";
            case "String" -> f.dictionary().isEmpty() ? "LIKE" : "EQ";
            default -> "EQ";
        });
        if ("int".equals(f.type())) c.setValidateType("IS_INTEGER");
        if ("decimal".equals(f.type()) && f.label().matches(".*(金额|单价|价格|费用|税额|价税合计).*"))
            c.setValidateType("IS_MONEY");
        if ("varchar".equals(f.type()) && f.dictionary().isEmpty()) {
            if (f.label().contains("邮箱") || f.label().contains("电子邮件") || f.name().matches("(.*_)?e?mail"))
                c.setValidateType("IS_EMAIL");
            else if (f.label().matches(".*(手机号|移动电话).*") || f.name().matches("(.*_)?mobile(_phone)?"))
                c.setValidateType("IS_MOBILE");
        }
        return c;
    }
}
