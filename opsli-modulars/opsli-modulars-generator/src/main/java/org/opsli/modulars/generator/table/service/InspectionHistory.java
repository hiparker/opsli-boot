package org.opsli.modulars.generator.table.service;

import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.UserUtil;
import org.opsli.plugins.generator.database.mysql.MySqlSyncBuilder.Snapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/** 仅归档服务端检测的结构，按租户、当前用户、表隔离。 */
@Service
public class InspectionHistory {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SCOPE = " tenant_id=? AND user_id=? AND table_id=? ";
    private final JdbcTemplate jdbc;

    public InspectionHistory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Entry(String id, String tableName, boolean exists, int differenceCount, String createdAt) {}

    public void append(String tableId, Snapshot snapshot) {
        var report = snapshot.report();
        jdbc.update("""
                INSERT INTO gen_inspection_history
                (tenant_id,user_id,table_id,table_name,table_exists,difference_count,snapshot)
                VALUES (?,?,?,?,?,?,?)
                """, UserUtil.getTenantId(), UserUtil.getUser().getId(), tableId, report.tableName(),
                report.exists(), report.differences().size(), JSON.writeValueAsBytes(snapshot));
    }

    public List<Entry> list(String tableId, Long before) {
        return jdbc.query("SELECT id,table_name,table_exists,difference_count,created_at FROM gen_inspection_history WHERE "
                        + SCOPE + " AND id < ? ORDER BY id DESC LIMIT 11",
                (rs, n) -> new Entry(rs.getString(1), rs.getString(2), rs.getBoolean(3),
                        rs.getInt(4), rs.getString(5)),
                UserUtil.getTenantId(), UserUtil.getUser().getId(), tableId, before == null ? Long.MAX_VALUE : before);
    }

    public Snapshot read(String tableId, long id) {
        var rows = jdbc.query("SELECT snapshot FROM gen_inspection_history WHERE " + SCOPE + " AND id=?",
                (rs, n) -> JSON.readValue(rs.getBytes(1), Snapshot.class),
                UserUtil.getTenantId(), UserUtil.getUser().getId(), tableId, id);
        if (rows.isEmpty()) throw new ServiceException(50175, "找不到此检测记录");
        return rows.getFirst();
    }
}
