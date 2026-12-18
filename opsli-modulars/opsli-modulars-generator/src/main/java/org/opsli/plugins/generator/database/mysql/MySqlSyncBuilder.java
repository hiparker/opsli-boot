/**
 * Copyright 2020 OPSLI 快速开发平台 https://www.opsli.com
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */
package org.opsli.plugins.generator.database.mysql;

import cn.hutool.crypto.digest.DigestUtil;
import org.opsli.common.utils.Props;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.opsli.plugins.generator.SyncPreview;
import org.opsli.plugins.generator.SyncStrategy;
import org.opsli.plugins.generator.enums.DataBaseType;
import org.opsli.plugins.generator.exception.GeneratorException;
import org.opsli.plugins.generator.msg.GeneratorMsg;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** 仅新建表或追加可空列。MySQL DDL 会隐式提交，所有检查须在唯一一条 DDL 前完成。 */
@Service
public class MySqlSyncBuilder implements SyncStrategy {
    private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9_]{1,64}");
    private static final List<String> EXCLUDED = new Props("generator.yaml").getList("opsli.exclude-tables");
    private final JdbcTemplate jdbc;
    private final IGenTableService tables;

    public MySqlSyncBuilder(JdbcTemplate jdbc, IGenTableService tables) {
        this.jdbc = jdbc;
        this.tables = tables;
    }

    @Override
    public DataBaseType getType() {
        return DataBaseType.MYSQL;
    }

    @Override
    public SyncPreview preview(GenTableAndColumnModel model) {
        return plan(model).preview();
    }

    @Override
    public void execute(GenTableAndColumnModel model, String fingerprint) {
        Plan plan = verified(model, fingerprint);
        apply(model, plan);
    }

    public String script(GenTableAndColumnModel model, String fingerprint) {
        return verified(model, fingerprint).sql();
    }

    private Plan verified(GenTableAndColumnModel model, String fingerprint) {
        Plan plan = plan(model);
        if (!plan.preview().fingerprint().equals(fingerprint)) {
            throw new GeneratorException(50103, "表结构或配置已变化，请重新预览后再同步");
        }
        return plan;
    }

    private void apply(GenTableAndColumnModel model, Plan plan) {
        if (!plan.sql().isEmpty()) {
            jdbc.execute(plan.sql());
        }
        if (!plan.sql().isEmpty() || !"1".equals(model.getIzSync())) {
            tables.renewSyncState(model.getId(), model.getVersion());
        }
    }

    record Column(String name, String type, Long length, Integer precision, Integer scale,
                  boolean primary, boolean required) {}
    record Plan(SyncPreview preview, String sql) {}

    private Plan plan(GenTableAndColumnModel model) {
        return build(model, readColumns(model));
    }

    private List<Column> readColumns(GenTableAndColumnModel model) {
        checkTable(model);
        return jdbc.query("""
                SELECT COLUMN_NAME, DATA_TYPE, CHARACTER_MAXIMUM_LENGTH,
                       NUMERIC_PRECISION, NUMERIC_SCALE, COLUMN_KEY, IS_NULLABLE
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
                ORDER BY ORDINAL_POSITION
                """, (rs, n) -> new Column(rs.getString(1), rs.getString(2),
                rs.getObject(3, Long.class), rs.getObject(4, Integer.class),
                rs.getObject(5, Integer.class), "PRI".equals(rs.getString(6)),
                "NO".equals(rs.getString(7))), model.getTableName());
    }

    public record Difference(String field, String configured, String actual, String reason) {}
    public record Inspection(String tableName, boolean exists, int configuredCount, int actualCount,
                             List<Difference> differences) {}

    public record Snapshot(Inspection report, List<Difference> fields) {}

    public Snapshot snapshot(GenTableAndColumnModel model) {
        return snapshot(model, readColumns(model));
    }

    public Inspection inspect(GenTableAndColumnModel model) {
        return inspect(model, readColumns(model));
    }

    private static String describe(String type, boolean primary, boolean required) {
        return type + (primary ? " PRIMARY KEY" : required ? " NOT NULL" : " NULL");
    }

    private static String describe(Column column) {
        String type = column.type();
        type += switch (type) {
            case "char", "varchar" -> "(" + column.length() + ")";
            case "decimal", "float", "double" -> column.scale() == null ? "" : "(" + column.precision() + "," + column.scale() + ")";
            case "bit" -> "(" + column.precision() + ")";
            default -> "";
        };
        return describe(type, column.primary(), column.required());
    }

    // 只读检测复用同步的类型规则，但不构建或执行 DDL，也不因第一处差异中止。
    static Inspection inspect(GenTableAndColumnModel model, List<Column> columns) {
        return snapshot(model, columns).report();
    }

    static Snapshot snapshot(GenTableAndColumnModel model, List<Column> columns) {
        var remaining = new LinkedHashMap<String, Column>();
        for (var column : columns) remaining.put(column.name(), column);
        var details = new ArrayList<Difference>();
        var fields = model.getColumnList();
        if (fields == null || fields.isEmpty()) throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_FIELD_NULL);
        for (var field : fields) {
            String name = field.getFieldName();
            var current = remaining.remove(name);
            boolean primary = "1".equals(field.getIzPk());
            boolean required = primary || "1".equals(field.getIzNotNull());
            String expected;
            try {
                expected = type(field);
            } catch (GeneratorException e) {
                details.add(new Difference(name, describe(field.getFieldType(), primary, required),
                        current == null ? null : describe(current), "类型或精度需人工核对"));
                continue;
            }
            var reasons = new ArrayList<String>();
            if (current == null) reasons.add("仅配置");
            else {
                if (!matches(current, field, expected)) reasons.add("类型或长度");
                if (primary != current.primary()) reasons.add("主键");
                if (required != current.required()) reasons.add("非空约束");
            }
            details.add(new Difference(name, describe(expected, primary, required),
                    current == null ? null : describe(current), String.join("、", reasons)));
        }
        for (var extra : remaining.values())
            details.add(new Difference(extra.name(), null, describe(extra), "仅数据库"));
        var differences = details.stream().filter(d -> !d.reason().isEmpty()).toList();
        return new Snapshot(new Inspection(model.getTableName(), !columns.isEmpty(), fields.size(),
                columns.size(), differences), details);
    }

    static void checkTable(GenTableAndColumnModel model) {
        String name = model.getTableName();
        identifier(name);
        String old = model.getOldTableName();
        if (EXCLUDED.stream().anyMatch(t -> t.equalsIgnoreCase(name) || t.equalsIgnoreCase(old))) {
            throw new GeneratorException(GeneratorMsg.EXCEPTION_SYNC_CORE);
        }
        if (old != null && !old.isBlank() && !old.equals(name)) {
            throw blocked("不支持自动重命名表，请核对原表 " + old);
        }
    }

    static Plan build(GenTableAndColumnModel model, List<Column> columns) {
        if (model.getColumnList() == null || model.getColumnList().isEmpty()) {
            throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_FIELD_NULL);
        }
        boolean create = columns.isEmpty();
        var remaining = new LinkedHashMap<String, Column>();
        for (Column column : columns) {
            remaining.put(column.name(), column);
        }
        if (create && model.getColumnList().stream().filter(c -> "1".equals(c.getIzPk())).count() > 1) {
            throw blocked("新建表只支持单字段主键");
        }
        var names = new HashSet<String>();
        var definitions = new ArrayList<String>();
        for (var field : model.getColumnList()) {
            String name = field.getFieldName();
            String quotedName = identifier(name);
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new GeneratorException(GeneratorMsg.EXCEPTION_TABLE_COLUMN_FIELD_NAME_REPEAT);
            }
            Column current = remaining.remove(name);
            String type = type(field);
            boolean primary = "1".equals(field.getIzPk());
            boolean required = primary || "1".equals(field.getIzNotNull());
            if (current != null) {
                if (!matches(current, field, type) || primary != current.primary() || required != current.required()) {
                    throw blocked("字段 " + name + " 的类型、长度、主键或非空约束有变化");
                }
                continue;
            }
            if (!create && required) {
                throw blocked("已有表不能自动新增主键或非空字段 " + name);
            }
            definitions.add(quotedName + " " + type + (primary ? " PRIMARY KEY" : required ? " NOT NULL" : " NULL")
                    + " COMMENT " + comment(field.getFieldComments()));
        }
        if (!remaining.isEmpty()) {
            throw blocked("检测到删除或重命名字段 " + String.join("、", remaining.keySet()));
        }

        String table = identifier(model.getTableName());
        String operation = create ? "create" : definitions.isEmpty() ? "unchanged" : "add";
        String sql = switch (operation) {
            case "create" -> "CREATE TABLE " + table + " (" + String.join(", ", definitions)
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT="
                    + comment(model.getComments());
            case "add" -> "ALTER TABLE " + table + " ADD COLUMN " + String.join(", ADD COLUMN ", definitions);
            default -> "";
        };
        String hash = DigestUtil.sha256Hex(model.getId() + ":" + model.getVersion() + ":" + columns + ":" + sql);
        return new Plan(new SyncPreview(model.getTableName(), operation, List.copyOf(definitions), hash), sql);
    }

    private static boolean matches(Column column, GenTableColumnModel field, String type) {
        int args = type.indexOf('(');
        String base = args < 0 ? type : type.substring(0, args);
        if (!base.equalsIgnoreCase(column.type())) return false;
        return switch (base) {
            case "varchar", "char" -> column.length() != null && column.length().longValue() == field.getFieldLength();
            case "decimal", "float", "double" -> args < 0
                    ? column.scale() == null
                    : type.equals(base + "(" + column.precision() + "," + column.scale() + ")");
            case "bit" -> Objects.equals(column.precision(), Objects.requireNonNullElse(field.getFieldLength(), 1));
            default -> true; // 整数显示宽度不影响存储范围
        };
    }

    private static String type(GenTableColumnModel field) {
        String type = Objects.toString(field.getFieldType(), "").toLowerCase(Locale.ROOT);
        if (MySqlSyncColumnType.INSTANCE.getAttr(type) == null) {
            throw blocked("不支持的字段类型 " + field.getFieldName());
        }
        Integer length = field.getFieldLength();
        int scale = Objects.requireNonNullElse(field.getFieldPrecision(), 0);
        return switch (type) {
            case "integer" -> "int";
            case "char", "varchar", "bit" -> {
                if (length == null && type.equals("bit")) yield type;
                if (length == null || length <= 0) throw blocked("请检查字段长度 " + field.getFieldName());
                yield type + "(" + length + ")";
            }
            case "decimal", "float", "double" -> {
                if (!type.equals("decimal") && field.getFieldPrecision() == null) yield type;
                if (length == null || length < 0 || scale < 0 || (long) length + scale > 65 || length + scale == 0) {
                    throw blocked("请检查字段精度 " + field.getFieldName());
                }
                yield type + "(" + (length + scale) + "," + scale + ")";
            }
            default -> type;
        };
    }

    private static String identifier(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            throw blocked("表名和字段名只能包含 1 至 64 个字母、数字或下划线");
        }
        return "`" + name + "`";
    }

    private static String comment(String value) {
        return "'" + Objects.toString(value, "").replace("\\", "\\\\").replace("'", "''") + "'";
    }

    private static GeneratorException blocked(String reason) {
        return new GeneratorException(50104, reason + "，未执行同步，请核对配置或手工迁移");
    }
}
