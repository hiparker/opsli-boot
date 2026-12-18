package org.opsli.modulars.generator.logs.service;

import javax.lang.model.SourceVersion;
import java.util.Objects;
import cn.hutool.crypto.digest.DigestUtil;
import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.opsli.plugins.generator.strategy.create.CodePreview;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** 客户端只提交生成参数和选择编号，不接受客户端提供的文件路径或源码。 */
public record GenerationBatch(List<Config> tables, List<Selection> selections) {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    public record Selection(String stamp, String fingerprint, String selected, Boolean skip) {
        public Selection(String stamp, String fingerprint, String selected) {
            this(stamp, fingerprint, selected, false);
        }

        public List<CodePreview.Source> resolve(CodePreview preview) {
            if (!Boolean.TRUE.equals(skip)) return preview.select(fingerprint, selected);
            if (!"".equals(selected)) throw new ServiceException(50166, "跳过的表不能同时选择文件");
            preview.verifyFingerprint(fingerprint);
            return List.of();
        }
    }
    public record Config(String tableId, String id, Integer version, String tableType, String templateId,
                         String packageName, String moduleName, String subModuleName, String authorName,
                         String codeTitle, String codeTitleBrief) {
        GenLogsModel model() {
            GenerationPresets.checkCommon(packageName, moduleName, authorName, templateId, tableType);
            if (tableId == null || tableId.isBlank() || tableId.length() > 19
                    || id != null && (id.isBlank() || id.length() > 19 || version == null || version < 0)
                    || id == null && version != null
                    || subModuleName == null || !subModuleName.matches("[a-zA-Z]{1,40}")
                    || !SourceVersion.isName(subModuleName.toLowerCase(Locale.ROOT))
                    || codeTitle == null || !codeTitle.matches("[一-龥a-zA-Z0-9_]{1,100}")
                    || codeTitleBrief == null || !codeTitleBrief.matches("[一-龥a-zA-Z0-9_]{1,100}"))
                throw new ServiceException(50164, "请检查生成记录版本、子模块名、标题和简介");
            var model = new GenLogsModel();
            model.setId(id);
            model.setVersion(version);
            model.setTableId(tableId);
            model.setTableType(tableType);
            model.setTemplateId(templateId);
            model.setPackageName(packageName);
            model.setModuleName(moduleName.toLowerCase(Locale.ROOT));
            model.setSubModuleName(subModuleName.toLowerCase(Locale.ROOT));
            model.setAuthorName(authorName);
            model.setCodeTitle(codeTitle);
            model.setCodeTitleBrief(codeTitleBrief);
            return model;
        }
    }

    public List<GenLogsModel> models(boolean generating) {
        if (tables == null || tables.size() < 2 || tables.size() > 10 || tables.stream().anyMatch(Objects::isNull))
            throw new ServiceException(50165, "每次请选择 2 至 10 张表");
        if (generating && (selections == null || selections.size() != tables.size()
                || selections.stream().anyMatch(s -> s == null || s.stamp() == null || s.fingerprint() == null
                || s.selected() == null || s.selected().length() > 8192)))
            throw new ServiceException(50166, "请重新预览每张表并选择文件");
        var ids = new HashSet<String>();
        var names = new HashSet<String>();
        var models = tables.stream().map(Config::model).toList();
        var first = models.getFirst();
        for (var model : models) {
            if (!first.getTemplateId().equals(model.getTemplateId()) || !first.getTableType().equals(model.getTableType())
                    || !first.getPackageName().equals(model.getPackageName()) || !first.getModuleName().equals(model.getModuleName())
                    || !first.getAuthorName().equals(model.getAuthorName()))
                throw new ServiceException(50160, "同一批次必须使用相同的公共参数");
            if (!ids.add(model.getTableId().toLowerCase(Locale.ROOT))
                    || !names.add(model.getModuleName() + "/" + model.getSubModuleName()))
                throw new ServiceException(50167, "请勿重复选择表或使用相同的模块路径");
        }
        return models;
    }

    // 将整批顺序、生成参数及版本绑定到各自的预览，不能拼接不同批次的确认参数。
    public CodePreview bind(int index, CodePreview rendered) {
        String fingerprint = DigestUtil.sha256Hex(JSON.writeValueAsString(tables) + ":" + index + ":" + rendered.fingerprint());
        return new CodePreview(rendered.stamp(), fingerprint, rendered.files());
    }
}
