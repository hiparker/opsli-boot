package org.opsli.modulars.generator.table.web;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.modulars.generator.table.design.DesignRelations;
import org.opsli.modulars.generator.table.design.TableDraft;
import org.opsli.modulars.generator.table.entity.GenTable;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.wrapper.GenTableModel;
import org.opsli.plugins.generator.utils.GeneratorHandleUtil;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@ApiRestController("/{ver}/generator/design/relation")
public class DesignRelationController extends BaseRestController<GenTable, GenTableModel, IGenTableService> {
    private final DesignRelations relations;

    public DesignRelationController(DesignRelations relations) {
        this.relations = relations;
    }

    @PostMapping("/save")
    @PreAuthorize("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_insert')")
    public ResultWrapper<?> save(@RequestBody Map<String, Object> input) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        try {
            var values = new java.util.HashMap<>(input);
            Object option = values.getOrDefault("multiTenant", false);
            if (!(option instanceof Boolean multiTenant)) throw new ServiceException(50181, "多租户选项无效");
            values.remove("multiTenant");
            var draft = TableDraft.parse(values);
            return ResultWrapper.getSuccessResultWrapper(multiTenant ? relations.save(draft, true) : relations.save(draft));
        } catch (ConcurrencyFailureException conflict) {
            throw new ServiceException(50181, "主子表保存冲突，请刷新列表核对表名后再试");
        }
    }

    @GetMapping("/get")
    @PreAuthorize("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_create')")
    public ResultWrapper<?> getRelation(@RequestParam String tableId) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(relations.find(tableId));
    }
}
