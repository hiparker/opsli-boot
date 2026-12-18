package org.opsli.modulars.generator.logs.service;

import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.opsli.plugins.generator.strategy.create.CodePreview;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** 仅归档实际交付的文件。历史不保存鉴权信息，也不参与业务表的同步。 */
@Service
public class GenerationHistory {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SCOPE = " tenant_id=? AND user_id=? AND table_id=? ";
    private final JdbcTemplate jdbc;
    private final GenerationIndex index;

    public GenerationHistory(JdbcTemplate jdbc, GenerationIndex index) {
        this.index = index;
        this.jdbc = jdbc;
    }

    public record Options(String tableType, String templateId, String packageName, String moduleName,
                          String subModuleName, String codeTitle, String codeTitleBrief, String authorName,
                          String childTableId, String foreignKey) {}
    public record Snapshot(Options options, String stamp, List<CodePreview.Source> files) {}
    public record Entry(String id, String title, int fileCount, String createdAt) {}

    static byte[] encode(Snapshot value) {
        var output = new ByteArrayOutputStream();
        try (var zip = new GZIPOutputStream(output)) {
            zip.write(JSON.writeValueAsBytes(value));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return output.toByteArray();
    }

    static Snapshot decode(byte[] bytes) {
        try (var zip = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            return JSON.readValue(zip, Snapshot.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void append(GenLogsModel m, String stamp, List<CodePreview.Source> files) {
        index.record(m, stamp, files);
        var options = new Options(m.getTableType(), m.getTemplateId(), m.getPackageName(), m.getModuleName(),
                m.getSubModuleName(), m.getCodeTitle(), m.getCodeTitleBrief(), m.getAuthorName(),
                m.getChildTableId(), m.getForeignKey());
        jdbc.update("INSERT INTO gen_code_history (tenant_id,user_id,table_id,title,file_count,created_at,snapshot) VALUES (?,?,?,?,?,?,?)",
                UserUtil.getTenantId(), UserUtil.getUser().getId(), m.getTableId(), m.getCodeTitle(),
                files.size(), LocalDateTime.now().withNano(0), encode(new Snapshot(options, stamp, files)));
    }

    public List<Entry> list(String tableId, Long before) {
        return jdbc.query("SELECT id,title,file_count,created_at FROM gen_code_history WHERE " + SCOPE
                        + "AND id < ? ORDER BY id DESC LIMIT 11",
                (rs, i) -> new Entry(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4)),
                UserUtil.getTenantId(), UserUtil.getUser().getId(), tableId, before == null ? Long.MAX_VALUE : before);
    }

    public Snapshot read(String tableId, long id) {
        var results = jdbc.query("SELECT snapshot FROM gen_code_history WHERE " + SCOPE + "AND id=?",
                (rs, i) -> decode(rs.getBytes(1)), UserUtil.getTenantId(), UserUtil.getUser().getId(), tableId, id);
        if (results.isEmpty()) throw new ServiceException(50148, "找不到此生成版本");
        return results.getFirst();
    }
}
