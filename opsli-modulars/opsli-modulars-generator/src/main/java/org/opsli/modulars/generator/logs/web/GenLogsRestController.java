/**
 * Copyright 2020 OPSLI 快速开发平台 https://www.opsli.com
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */
package org.opsli.modulars.generator.logs.web;

import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import io.swagger.v3.oas.annotations.Operation;
import org.opsli.modulars.generator.logs.service.GenerationHistory;
import org.opsli.modulars.generator.logs.service.MenuReview;
import org.opsli.plugins.generator.strategy.create.CodeBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.List;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.core.log.annotation.OperateLogger;
import org.opsli.core.log.enums.ModuleEnum;
import org.opsli.core.log.enums.OperationTypeEnum;
import org.opsli.modulars.generator.logs.api.GenLogsApi;
import org.opsli.modulars.generator.logs.entity.GenLogs;
import org.opsli.modulars.generator.logs.service.IGenLogsService;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.opsli.plugins.generator.strategy.create.CodePreview;
import org.opsli.modulars.generator.logs.service.BatchSelection;
import org.opsli.modulars.generator.logs.service.GenerationBatch;
import org.opsli.plugins.generator.utils.GeneratorHandleUtil;
import org.springframework.security.access.prepost.PreAuthorize;


/**
 * 代码生成器日志
 *
 * @author Pace
 * @date 2020-09-16 17:34
 */
@Tag(name = GenLogsApi.TITLE)
@ApiRestController("/{ver}/generator/logs")
public class GenLogsRestController extends BaseRestController<GenLogs, GenLogsModel, IGenLogsService>
        implements GenLogsApi {

    @Autowired
    private GenerationHistory history;

    @Autowired
    private MenuReview menus;

    @PostMapping("/menuPreview")
    @PreAuthorize("hasAuthority('dev_generator_createMenu') and hasAuthority('system_menu_select')")
    public ResultWrapper<?> menuPreview(String menuParentId, String tableId) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(menus.preview(menuParentId, tableId));
    }

    @PostMapping("/confirmMenu")
    @PreAuthorize("hasAuthority('dev_generator_createMenu') and hasAuthority('system_menu_select')")
    @OperateLogger(description = "确认生成菜单",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.INSERT, db = true)
    public ResultWrapper<?> confirmMenu(String menuParentId, String tableId, String fingerprint) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        menus.confirm(menuParentId, tableId, fingerprint);
        return ResultWrapper.getSuccessResultWrapper();
    }

    @Operation(summary = "核对批量选表并读取各表最近一次生成参数")
    @PostMapping("/batchDefaults")
    @PreAuthorize("hasAuthority('dev_generator_select') and hasAuthority('dev_generator_create')")
    public ResultWrapper<List<BatchSelection.Defaults>> batchDefaults(@RequestBody BatchSelection selection) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(IService.batchDefaults(selection));
    }

    @PostMapping("/previewBatch")
    @PreAuthorize("hasAuthority('dev_generator_create')")
    public ResultWrapper<List<CodePreview>> previewBatch(@RequestBody GenerationBatch batch) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(IService.previewBatch(batch));
    }

    @PostMapping("/createBatch")
    @PreAuthorize("hasAuthority('dev_generator_create')")
    @OperateLogger(description = "批量生成代码", module = ModuleEnum.MODULE_GENERATOR,
            operationType = OperationTypeEnum.INSERT, db = true)
    public void createBatch(@RequestBody GenerationBatch batch, HttpServletResponse response) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        var files = IService.createBatch(batch);
        CodeBuilder.INSTANCE.download(batch.selections().getFirst().stamp(), files, response);
    }

    @GetMapping("/history")
    @PreAuthorize("hasAuthority('dev_generator_create')")
    public ResultWrapper<List<GenerationHistory.Entry>> history(String tableId, Long before) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(history.list(tableId, before));
    }

    @GetMapping("/revision")
    @PreAuthorize("hasAuthority('dev_generator_create')")
    public ResultWrapper<GenerationHistory.Snapshot> revision(String tableId, long id) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(history.read(tableId, id));
    }

    @GetMapping("/downloadRevision")
    @PreAuthorize("hasAuthority('dev_generator_create')")
    public void downloadRevision(String tableId, long id, HttpServletResponse response) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        var snapshot = history.read(tableId, id);
        CodeBuilder.INSTANCE.download(snapshot.stamp(), snapshot.files(), response);
    }

    @Operation(summary = "获得当前表生成记录")
    @PreAuthorize("hasAuthority('dev_generator_select')")
    @Override
    public ResultWrapper<GenLogsModel> getByTableId(String tableId) {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        GenLogsModel byTableId = IService.getByTableId(tableId);
        return ResultWrapper.getSuccessResultWrapper(byTableId);
    }

    @Operation(summary = "预览生成文件")
    @PreAuthorize("hasAuthority('dev_generator_create')")
    @Override
    public ResultWrapper<CodePreview> preview(HttpServletRequest request) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(IService.preview(parameters(request)));
    }

    // ApiWrapper 的链式 setter 不符合 JavaBeans 写方法约定，显式绑定以保留 id 和版本 0。
    static GenLogsModel parameters(HttpServletRequest request) {
        GenLogsModel model = new GenLogsModel();
        model.setId(request.getParameter("id"));
        String version = request.getParameter("version");
        if (version != null && !version.isBlank()) model.setVersion(Integer.valueOf(version));
        model.setTableId(request.getParameter("tableId"));
        model.setTableType(request.getParameter("tableType"));
        model.setTemplateId(request.getParameter("templateId"));
        model.setPackageName(request.getParameter("packageName"));
        model.setModuleName(request.getParameter("moduleName"));
        model.setSubModuleName(request.getParameter("subModuleName"));
        model.setCodeTitle(request.getParameter("codeTitle"));
        model.setCodeTitleBrief(request.getParameter("codeTitleBrief"));
        model.setAuthorName(request.getParameter("authorName"));
        model.setChildTableId(request.getParameter("childTableId"));
        model.setForeignKey(request.getParameter("foreignKey"));
        return model;
    }

    /**
     * 代码生成 修改
     */
    @Operation(summary = "代码生成")
    @PreAuthorize("hasAuthority('dev_generator_create')")
    @OperateLogger(description = "代码生成",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.INSERT, db = true)
    @Override
    public void create(HttpServletRequest request, HttpServletResponse response) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        GenLogsModel model = parameters(request);
        String stamp = request.getParameter("stamp");
        String fingerprint = request.getParameter("fingerprint");
        String selected = request.getParameter("selected");
        if (stamp == null && fingerprint == null && selected == null) {
            // 兼容未提供预览参数的 Vue 2 客户端
            IService.create(model, response);
        } else {
            IService.createReviewed(model, stamp, fingerprint, selected, response);
        }
    }

    /**
     * 生成菜单 修改
     *
     * @param menuParentId 上级菜单ID
     * @param tableId 表ID
     * @return ResultWrapper
     */
    @Operation(summary = "生成菜单")
    @PreAuthorize("hasAuthority('dev_generator_createMenu')")
    @OperateLogger(description = "代码生成 - 生成菜单",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.INSERT, db = true)
    @Override
    public ResultWrapper<?> createMenu(String menuParentId, String tableId) {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        // 演示模式 不允许操作
        super.demoError();

        // 调用生成菜单方法
        boolean menuFlag = IService.createMenu(menuParentId, tableId);
        if(!menuFlag){
            return ResultWrapper.getErrorResultWrapper();
        }
        return ResultWrapper.getSuccessResultWrapper();
    }

}
