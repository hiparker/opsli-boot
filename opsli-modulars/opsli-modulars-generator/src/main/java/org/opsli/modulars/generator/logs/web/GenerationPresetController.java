package org.opsli.modulars.generator.logs.web;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.modulars.generator.logs.entity.GenLogs;
import org.opsli.modulars.generator.logs.service.GenerationPresets;
import org.opsli.modulars.generator.logs.service.IGenLogsService;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.opsli.plugins.generator.utils.GeneratorHandleUtil;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@ApiRestController("/{ver}/generator/presets")
@PreAuthorize("hasAuthority('dev_generator_create')")
public class GenerationPresetController extends BaseRestController<GenLogs, GenLogsModel, IGenLogsService> {
    private final GenerationPresets presets;

    public GenerationPresetController(GenerationPresets presets) {
        this.presets = presets;
    }

    @GetMapping("/list")
    public ResultWrapper<?> list(String tableType) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(presets.list(tableType));
    }

    @PostMapping("/save")
    public ResultWrapper<?> savePreset(@RequestBody GenerationPresets.Preset preset) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        presets.save(preset);
        return ResultWrapper.getSuccessResultWrapper(true);
    }

    @PostMapping("/delete")
    public ResultWrapper<?> deletePreset(String tableType, String id, int version) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        presets.delete(tableType, id, version);
        return ResultWrapper.getSuccessResultWrapper(true);
    }
}
