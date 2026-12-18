package org.opsli.modulars.generator.logs.service;

import cn.hutool.crypto.digest.DigestUtil;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.opsli.plugins.generator.strategy.create.CodePreview;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** 按完整相对路径维护最近一次实际生成的摘要。预览只读，部分下载不覆盖其他文件。 */
@Service
public class GenerationIndex {
    private static final String OWNER = " tenant_id=? AND user_id=? AND table_id=? ";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("uuuuMMddHHmmss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    private final JdbcTemplate jdbc;

    public GenerationIndex(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    static String digest(CodePreview.Source source, String stamp) {
        var content = source.content().replace("\r\n", "\n").replace('\r', '\n');
        // 只忽略内置模板本次渲染的 @date 注释，保留业务代码中的日期。
        if (source.path().endsWith(".java")) {
            String date = LocalDateTime.parse(stamp, STAMP).format(DATE);
            content = content.replaceAll("(?m)^([ \\t]*\\*[ \\t]+@date[ \\t]+)" + Pattern.quote(date)
                    + "([ \\t]*)$", "$1#(currTime)$2");
        }
        return DigestUtil.sha256Hex(content);
    }

    private Map<String, String> load(GenLogsModel model) {
        var tenant = UserUtil.getTenantId();
        var user = UserUtil.getUser().getId();
        var hashes = new HashMap<String, String>();
        jdbc.query("SELECT path_hash,content_hash FROM gen_code_file WHERE " + OWNER + "AND template_id=?",
                rs -> { hashes.put(rs.getString(1), rs.getString(2)); },
                tenant, user, model.getTableId(), model.getTemplateId());
        return hashes.isEmpty() ? fromHistory(model) : hashes;
    }

    private Map<String, String> fromHistory(GenLogsModel model) {
        var hashes = new HashMap<String, String>();
        // 首次升级时从最近十次历史恢复，同一路径以最新下载为准，范围外按新增处理。
        return jdbc.query("SELECT snapshot FROM gen_code_history WHERE " + OWNER + "ORDER BY id DESC LIMIT 10",
                (ResultSetExtractor<Map<String, String>>) rs -> {
                    while (rs.next()) {
                        var snapshot = GenerationHistory.decode(rs.getBytes(1));
                        if (!model.getTemplateId().equals(snapshot.options().templateId())) continue;
                        for (var file : snapshot.files())
                            hashes.computeIfAbsent(DigestUtil.sha256Hex(file.path()), k -> digest(file, snapshot.stamp()));
                    }
                    return hashes;
                }, UserUtil.getTenantId(), UserUtil.getUser().getId(), model.getTableId());
    }

    static CodePreview compare(CodePreview preview, Map<String, String> hashes) {
        var changes = preview.files().stream().map(file -> {
            String before = hashes.get(DigestUtil.sha256Hex(file.path()));
            if (before == null) return "NEW";
            return before.equals(digest(file, preview.stamp())) ? "SAME" : "CHANGED";
        }).toList();
        return new CodePreview(preview.stamp(), preview.fingerprint(), preview.files(), changes);
    }

    public CodePreview compare(GenLogsModel model, CodePreview preview) {
        return compare(preview, load(model));
    }

    public void record(GenLogsModel model, String stamp, List<CodePreview.Source> files) {
        var hashes = new HashMap<String, String>();
        var tenant = UserUtil.getTenantId();
        var user = UserUtil.getUser().getId();
        Boolean initialized = jdbc.query("SELECT 1 FROM gen_code_file WHERE " + OWNER + "AND template_id=? LIMIT 1",
                (ResultSetExtractor<Boolean>) rs -> rs.next(), tenant, user, model.getTableId(), model.getTemplateId());
        if (!Boolean.TRUE.equals(initialized)) hashes.putAll(fromHistory(model));
        for (var source : files) hashes.put(DigestUtil.sha256Hex(source.path()), digest(source, stamp));
        jdbc.batchUpdate("INSERT INTO gen_code_file (tenant_id,user_id,table_id,template_id,path_hash,content_hash)"
                        + " VALUES (?,?,?,?,?,?) ON DUPLICATE KEY UPDATE content_hash=?",
                hashes.entrySet().stream().map(entry -> new Object[]{tenant, user, model.getTableId(),
                        model.getTemplateId(), entry.getKey(), entry.getValue(), entry.getValue()}).toList());
    }
}
