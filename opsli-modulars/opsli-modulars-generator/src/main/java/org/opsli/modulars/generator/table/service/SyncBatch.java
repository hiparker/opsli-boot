package org.opsli.modulars.generator.table.service;

import lombok.extern.slf4j.Slf4j;
import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.opsli.plugins.generator.SyncPreview;
import org.opsli.plugins.generator.database.mysql.MySqlSyncBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** 不接受客户端 SQL。整批先校验，执行前每张表再取一次最新定义。 */
@Slf4j
public class SyncBatch {
    public record Target(String id, String tableName, String fingerprint) {}
    public record Preview(String id, SyncPreview plan, String error) {}
    public record Result(String id, String status, String message) {}

    private final MySqlSyncBuilder mysql;
    private final Function<String, GenTableAndColumnModel> load;

    public SyncBatch(MySqlSyncBuilder mysql, Function<String, GenTableAndColumnModel> load) {
        this.mysql = mysql;
        this.load = load;
    }

    static void validate(List<Target> targets, int min, boolean confirmed) {
        if (targets == null || targets.size() < min || targets.size() > 10)
            throw new ServiceException(50176, "请选择 " + min + " 至 10 张表");
        var ids = new HashSet<String>();
        var names = new HashSet<String>();
        for (var target : targets) {
            if (target == null || target.id() == null || !target.id().matches("[1-9][0-9]{0,18}")
                    || !ids.add(target.id()) || target.tableName() == null || target.tableName().isBlank()
                    || !names.add(target.tableName().toLowerCase(Locale.ROOT)))
                throw new ServiceException(50176, "表信息不完整或重复，请重新选择");
            if (confirmed && (target.fingerprint() == null || !target.fingerprint().matches("[0-9a-f]{64}")))
                throw new ServiceException(50103, "缺少有效指纹，请重新预览");
        }
    }

    private GenTableAndColumnModel current(Target target) {
        var model = load.apply(target.id());
        if (!target.tableName().equals(model.getTableName()))
            throw new ServiceException(50103, "表名已变化，请重新选表");
        return model;
    }

    public List<Preview> preview(List<Target> targets) {
        validate(targets, 2, false);
        return targets.stream().map(t -> {
            try {
                return new Preview(t.id(), mysql.preview(current(t)), null);
            } catch (ServiceException ex) {
                return new Preview(t.id(), null, ex.getMessage());
            }
        }).toList();
    }

    private List<String> verify(List<Target> targets, int min) {
        validate(targets, min, true);
        return targets.stream().map(t -> mysql.script(current(t), t.fingerprint())).toList();
    }

    public String export(List<Target> targets) {
        var statements = verify(targets, 1);
        var out = new StringBuilder("-- OPSLI MySQL 8 · 请先核对目标库和备份，DDL 会隐式提交\n");
        for (int i = 0; i < statements.size(); i++) {
            var sql = statements.get(i);
            if (sql.isEmpty()) out.append("-- ").append(targets.get(i).tableName()).append(" 结构一致，无 DDL\n");
            else out.append(sql).append(";\n");
        }
        return out.toString();
    }

    public List<Result> execute(List<Target> targets) {
        verify(targets, 2);
        var results = new ArrayList<Result>();
        boolean stopped = false;
        for (var target : targets) {
            if (stopped) {
                results.add(new Result(target.id(), "skipped", "未执行"));
                continue;
            }
            try {
                mysql.execute(current(target), target.fingerprint());
                results.add(new Result(target.id(), "success", "同步成功"));
            } catch (RuntimeException e) {
                log.error("批量同步中止，表 ID={}", target.id(), e);
                String message = e instanceof ServiceException ? e.getMessage() : "执行异常";
                results.add(new Result(target.id(), "failed", message + "，请复查数据库结构和同步状态"));
                stopped = true;
            }
        }
        return results;
    }
}
