package org.opsli.modulars.generator.table.web;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.modulars.generator.table.design.DesignDictionaries;
import org.opsli.modulars.generator.table.entity.GenTable;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.wrapper.GenTableModel;
import org.opsli.plugins.generator.utils.GeneratorHandleUtil;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@ApiRestController("/{ver}/generator/design/dictionary")
public class DesignDictionaryController extends BaseRestController<GenTable, GenTableModel, IGenTableService> {
    private static final String READ = "hasAuthority('dev_generator_select') and hasAuthority('dev_generator_insert')"
            + " and hasAuthority('system_dict_select')";
    private final DesignDictionaries dictionaries;

    public DesignDictionaryController(DesignDictionaries dictionaries) {
        this.dictionaries = dictionaries;
    }

    @GetMapping("/matches")
    @PreAuthorize(READ)
    public ResultWrapper<?> matches(@RequestParam String code, @RequestParam String label,
                                    @RequestParam(defaultValue = "") String search) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(dictionaries.matches(code, label, search));
    }

    @PostMapping("/create")
    @PreAuthorize(READ + " and hasAuthority('system_dict_insert')")
    public ResultWrapper<?> create(@RequestBody Map<String,Object> input) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        return ResultWrapper.getSuccessResultWrapper(dictionaries.create(input));
    }
}
