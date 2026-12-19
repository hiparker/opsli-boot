package org.opsli.modulars.generator.table.web;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.modulars.generator.table.design.TableDesigner;
import org.opsli.modulars.generator.table.design.TableDraft;
import org.opsli.modulars.generator.table.entity.GenTable;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.wrapper.GenTableModel;
import org.opsli.plugins.generator.utils.GeneratorHandleUtil;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

@ApiRestController("/{ver}/generator/design")
@PreAuthorize("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_insert')")
public class TableDesignController extends BaseRestController<GenTable, GenTableModel, IGenTableService> {
    private final TableDesigner designer;

    public TableDesignController(TableDesigner designer) {
        this.designer = designer;
    }

    @GetMapping("/capabilities")
    public ResultWrapper<?> capabilities() {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(designer.capabilities());
    }

    @PostMapping("/draft")
    public ResultWrapper<?> draft(@RequestBody Map<String, Object> request) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        boolean relations = Boolean.TRUE.equals(request.get("relations"));
        int size = request.size() - (relations ? 1 : 0);
        if (!(request.get("description") instanceof String text)
                || !(request.get("mode") instanceof String mode)
                || ("remote".equals(mode) ? size != 3 || !(request.get("version") instanceof Integer)
                : size != 2))
            throw new ServiceException(50181, "请提供业务描述和解析方式");
        if ("model".equals(mode) || "remote".equals(mode)) super.demoError();
        return ResultWrapper.getSuccessResultWrapper(designer.generate(text, mode, (Integer) request.get("version"), relations));
    }

    @PostMapping("/revise")
    public ResultWrapper<?> revise(@RequestBody Map<String, Object> request) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        if (request.size() != 4 || !(request.get("instruction") instanceof String instruction)
                || !(request.get("mode") instanceof String mode) || !(request.get("version") instanceof Integer version)
                || !(request.get("draft") instanceof Map<?, ?> draft))
            throw new ServiceException(50181, "请提供当前草稿、修改要求和模型配置版本");
        super.demoError();
        return ResultWrapper.getSuccessResultWrapper(designer.revise(instruction, mode, version, draft));
    }

    @PostMapping("/validate")
    public ResultWrapper<?> validateDraft(@RequestBody Map<String, Object> request) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        var draft = TableDraft.parse(request);
        var names = IService.findAllByTableName();
        if (names.stream().anyMatch(draft.tableName()::equalsIgnoreCase))
            throw new ServiceException(50181, draft.detail() == null ? "生成器已有同名表，请更换表名" : "主表名已存在，请更换");
        if (draft.detail() != null && names.stream().anyMatch(draft.detail().tableName()::equalsIgnoreCase))
            throw new ServiceException(50181, "子表名已存在，请更换");
        return ResultWrapper.getSuccessResultWrapper(draft);
    }
}
