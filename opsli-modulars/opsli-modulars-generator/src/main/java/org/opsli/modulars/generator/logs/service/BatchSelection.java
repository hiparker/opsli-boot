package org.opsli.modulars.generator.logs.service;

import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;

import java.util.HashSet;
import java.util.List;

/** 批量生成前核对选表快照，顺序决定公共参数取自哪张表。 */
public record BatchSelection(List<Table> tables) {
    public record Table(String id, String tableName, String tableType) {}
    public record Defaults(String tableId, String comments, GenLogsModel last) {}

    public List<String> ids() {
        if (tables == null || tables.size() < 2 || tables.size() > 10)
            throw new ServiceException(50165, "每次请选择 2 至 10 张表");
        var seen = new HashSet<String>();
        for (var table : tables) {
            if (table == null || table.id() == null || !table.id().matches("[1-9][0-9]{0,18}")
                    || !seen.add(table.id()) || table.tableType() == null || table.tableType().isBlank()
                    || !table.tableType().equals(tables.getFirst().tableType()))
                throw new ServiceException(50170, "请选择相同类型的表，不能重复选择");
        }
        return tables.stream().map(Table::id).toList();
    }
}
