package org.opsli.modulars.generator.table.web;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.core.utils.CryptoUtil;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.modulars.generator.table.design.TenantModels;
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

@ApiRestController("/{ver}/generator/models")
@PreAuthorize("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_model')")
public class ModelController extends BaseRestController<GenTable, GenTableModel, IGenTableService> {
    private final TenantModels models;

    public ModelController(TenantModels models) {
        this.models = models;
    }

    private static final String ADMIN = "hasAuthority('dev_generator_select') and hasAuthority('dev_generator_model')"
            + " and hasAuthority('system_options_select') and hasAuthority('system_options_update')";

    @GetMapping("/global")
    @PreAuthorize(ADMIN)
    public ResultWrapper<?> globalSettings() {
        return ResultWrapper.getSuccessResultWrapper(models.globalSettings().view());
    }

    @PostMapping("/global")
    @PreAuthorize(ADMIN)
    public ResultWrapper<?> saveGlobalSettings(@RequestBody Map<String, Object> input) {
        super.demoError();
        models.globalSettings().save(input);
        return ResultWrapper.getSuccessResultWrapper(true);
    }

    @PostMapping("/global/initialize")
    @PreAuthorize(ADMIN)
    public ResultWrapper<?> initializeKey(@RequestBody Map<String, Object> input) {
        super.demoError();
        models.globalSettings().initializeKey(TenantModels.testVersion(input));
        return ResultWrapper.getSuccessResultWrapper(true);
    }

    @GetMapping("/configuration")
    public ResultWrapper<?> configuration() {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(models.configuration());
    }

    @PostMapping("/save")
    public ResultWrapper<?> saveConfiguration(@RequestBody Map<String, Object> input) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        models.save(TenantModels.parse(input));
        return ResultWrapper.getSuccessResultWrapper(true);
    }

    @PostMapping("/custom")
    public ResultWrapper<?> saveCustom(@RequestBody Map<String, Object> input) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        if (input.size() != 1 || !(input.get("encryptData") instanceof String encrypted)
                || encrypted.isBlank() || encrypted.length() > 12000)
            throw new ServiceException(50181, "请加密提交模型配置");
        Object payload = CryptoUtil.asymmetricDecryptToObj(encrypted);
        if (!(payload instanceof Map<?, ?> config)) throw new ServiceException(50181, "模型配置格式有误");
        models.saveCustom(config);
        return ResultWrapper.getSuccessResultWrapper(true);
    }

    @PostMapping("/removeCustom")
    public ResultWrapper<?> removeCustom(@RequestBody Map<String, Object> input) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        models.removeCustom(TenantModels.testVersion(input));
        return ResultWrapper.getSuccessResultWrapper(true);
    }

    @PostMapping("/test")
    public ResultWrapper<?> testConnection(@RequestBody Map<String, Object> input) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        return ResultWrapper.getSuccessResultWrapper(models.test(TenantModels.testVersion(input)));
    }

    @GetMapping("/history")
    public ResultWrapper<?> history(int days, int page,
                                    @RequestParam(defaultValue = "") String purpose,
                                    @RequestParam(defaultValue = "") String result) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(models.history(days, page, purpose, result));
    }

    @GetMapping("/usage")
    public ResultWrapper<?> usage(int days) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(models.usage(days));
    }
}
