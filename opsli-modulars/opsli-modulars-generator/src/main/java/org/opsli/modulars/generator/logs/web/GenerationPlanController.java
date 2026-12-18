package org.opsli.modulars.generator.logs.web;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.modulars.generator.logs.entity.GenLogs;
import org.opsli.modulars.generator.logs.service.GenerationPlans;
import org.opsli.modulars.generator.logs.service.IGenLogsService;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.opsli.plugins.generator.utils.GeneratorHandleUtil;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@ApiRestController("/{ver}/generator/plans")
@PreAuthorize("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_create')")
public class GenerationPlanController extends BaseRestController<GenLogs, GenLogsModel, IGenLogsService> {
    private final GenerationPlans plans;

    public GenerationPlanController(GenerationPlans plans) {
        this.plans = plans;
    }

    @GetMapping("/list")
    public ResultWrapper<?> list() {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(plans.list());
    }

    @PostMapping("/save")
    public ResultWrapper<?> savePlan(@RequestBody GenerationPlans.Plan plan) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        return ResultWrapper.getSuccessResultWrapper(plans.save(plan));
    }

    @PostMapping("/delete")
    public ResultWrapper<?> deletePlan(String id, int version) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        plans.delete(id, version);
        return ResultWrapper.getSuccessResultWrapper(true);
    }
}
