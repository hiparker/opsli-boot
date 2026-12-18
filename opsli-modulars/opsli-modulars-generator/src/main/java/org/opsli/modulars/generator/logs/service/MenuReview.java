package org.opsli.modulars.generator.logs.service;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.api.web.system.menu.MenuApi;
import org.opsli.api.wrapper.system.menu.GeneratedMenu;
import org.opsli.api.wrapper.system.menu.MenuFullModel;
import org.opsli.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

@Service
public class MenuReview {
    private final IGenLogsService logs;
    private final MenuApi api;
    private final JdbcTemplate db;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public MenuReview(IGenLogsService logs, MenuApi api, JdbcTemplate db) {
        this.logs = logs;
        this.api = api;
        this.db = db;
    }

    public record Preview(String parent, String title, String path, GeneratedMenu menu, String fingerprint) {}
    private record Review(MenuFullModel model, Preview preview) {}

    public Preview preview(String parentId, String tableId) {
        return review(parentId, tableId, false).preview();
    }

    @Transactional(rollbackFor = Exception.class)
    public void confirm(String parentId, String tableId, String fingerprint) {
        Review review = review(parentId, tableId, true);
        if (!review.preview.fingerprint.equals(fingerprint))
            throw new ServiceException(50182, "生成记录或菜单已变更，请重新预览");
        if (!ResultWrapper.isSuccess(api.saveMenuByFull(review.model)))
            throw new ServiceException(50182, "生成菜单失败，请重新预览");
    }

    private record Parent(String name, String id, String parentId, String url, int version) {}

    private List<Parent> hierarchy(String id, boolean lock) {
        var parents = new ArrayList<Parent>();
        while (!"0".equals(id)) {
            if (parents.size() >= 20) throw new ServiceException(50182, "菜单层级过深或存在循环");
            var rows = db.query("""
                    SELECT menu_name,id,parent_id,url,version FROM sys_menu
                    WHERE id=? AND deleted='0' AND type IN ('0','1')
                    """ + (lock ? " FOR UPDATE" : ""), (r, i) -> new Parent(r.getString(1),
                    r.getString(2), r.getString(3), r.getString(4), r.getInt(5)), id);
            if (rows.isEmpty()) throw new ServiceException(50182, "上级菜单不可用，请重新选择");
            Parent current = rows.getFirst();
            if (current.url == null || current.url.isBlank() || current.url.contains(":"))
                throw new ServiceException(50182, "请选择具有站内路径的上级菜单");
            parents.add(current);
            id = current.parentId;
        }
        return parents;
    }

    private Review review(String parentId, String tableId, boolean lock) {
        if (parentId == null || !parentId.matches("[1-9][0-9]{0,18}") || tableId == null || tableId.isBlank())
            throw new ServiceException(50182, "请选择已有的上级菜单和数据表");
        var parents = hierarchy(parentId, lock);
        var log = logs.getByTableId(tableId);
        if (log == null) throw new ServiceException(50182, "请先生成代码");
        if (log.getModuleName() == null || !log.getModuleName().matches("[a-zA-Z]+")
                || log.getSubModuleName() == null || !log.getSubModuleName().matches("[a-zA-Z]+")
                || log.getCodeTitle() == null || log.getCodeTitle().length() > 50)
            throw new ServiceException(50182, "请核对生成记录中的标题、模块名和子模块名");
        var model = new MenuFullModel();
        model.setParentId(parentId);
        model.setTitle(log.getCodeTitle());
        model.setModuleName(log.getModuleName());
        model.setSubModuleName(log.getSubModuleName());
        var menu = GeneratedMenu.from(model);
        var permissions = menu.buttons().stream().map(GeneratedMenu.Button::permission).toList();
        if (permissions.stream().anyMatch(key -> key.length() > 50))
            throw new ServiceException(50182, "权限标识超过 50 个字符，请缩短模块名");
        var args = new ArrayList<>(List.of(parentId, menu.url(), menu.component()));
        args.addAll(permissions);
        String placeholders = String.join(",", Collections.nCopies(permissions.size(), "?"));
        if (db.queryForObject("""
                SELECT COUNT(*) FROM sys_menu WHERE deleted='0' AND
                ((parent_id=? AND url=?) OR component=? OR permissions IN (""" + placeholders + "))",
                Integer.class, args.toArray()) > 0)
            throw new ServiceException(50182, "菜单路径、组件或权限已存在，请核对已有菜单");
        String path = "";
        for (Parent parent : parents.reversed()) {
            path = (parent.url.startsWith("/") ? "" : path + "/") + parent.url;
        }
        path = (path + "/" + menu.url()).replaceAll("/{2,}", "/");
        var bytes = JSON.writeValueAsBytes(new Object[]{tableId, parents, log.getId(),
                log.getVersion(), model.getTitle(), menu});
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new Review(model, new Preview(parents.getFirst().name, model.getTitle(), path, menu, hash));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
