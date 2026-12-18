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
package org.opsli.modulars.generator.table.web;

import cn.hutool.core.convert.Convert;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.common.exception.ServiceException;
import org.opsli.common.utils.WrapperUtil;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.core.log.annotation.OperateLogger;
import org.opsli.core.log.enums.ModuleEnum;
import org.opsli.core.log.enums.OperationTypeEnum;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.persistence.Page;
import org.opsli.core.persistence.querybuilder.QueryBuilder;
import org.opsli.core.persistence.querybuilder.WebQueryBuilder;
import org.opsli.modulars.generator.column.service.IGenTableColumnService;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.importable.ImportTableUtil;
import org.opsli.modulars.generator.table.api.TableApi;
import org.opsli.modulars.generator.table.entity.GenTable;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.service.InspectionHistory;
import org.opsli.modulars.generator.table.service.SyncBatch;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.opsli.modulars.generator.table.wrapper.GenTableModel;
import org.opsli.plugins.generator.SqlSyncUtil;
import org.opsli.plugins.generator.database.mysql.MySqlSyncBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.opsli.plugins.generator.exception.GeneratorException;
import org.opsli.plugins.generator.msg.GeneratorMsg;
import org.opsli.plugins.generator.utils.GeneratorHandleUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.List;
import java.util.Map;


/**
 * 代码生成器 - 表
 *
 * @author Pace
 * @date 2020-09-16 17:34
 */
@Tag(name = TableApi.TITLE)
@Slf4j
@ApiRestController("/{ver}/generator/table")
public class GenTableRestController extends BaseRestController<GenTable, GenTableModel, IGenTableService>
        implements TableApi {

    @Autowired
    private IGenTableColumnService iGenTableColumnService;


    /**
     * 表 查一条
     * @param model 模型
     * @return ResultWrapper
     */
    @Operation(summary = "获得单条表 - ID")
    @PreAuthorize("hasAuthority('dev_generator_select')")
    @Override
    public ResultWrapper<GenTableAndColumnModel> get(GenTableModel model) {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        model = IService.get(model);

        GenTableAndColumnModel currModel = WrapperUtil.transformInstance(
                model, GenTableAndColumnModel.class
        );

        if(currModel == null){
            // 暂无数据
            throw new GeneratorException(GeneratorMsg.EXCEPTION_OTHER_NULL);
        }

        List<GenTableColumnModel> columnModelList = iGenTableColumnService.
                getByTableId(currModel.getId());

        currModel.setColumnList(columnModelList);

        return ResultWrapper.getSuccessResultWrapper(currModel);
    }

    /**
     * 表 查询分页
     * @param pageNo 当前页
     * @param pageSize 每页条数
     * @param request request
     * @return ResultWrapper
     */
    @Operation(summary = "获得分页数据 - 查询构造器")
    @PreAuthorize("hasAuthority('dev_generator_select')")
    @Override
    public ResultWrapper<?> findPage(Integer pageNo, Integer pageSize, HttpServletRequest request) {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        QueryBuilder<GenTable> queryBuilder = new WebQueryBuilder<>(GenTable.class, request.getParameterMap());
        Page<GenTable, GenTableModel> page = new Page<>(pageNo, pageSize);
        page.setQueryWrapper(queryBuilder.build());
        page = IService.findPage(page);

        return ResultWrapper.getSuccessResultWrapper(page.getPageData());
    }

    /**
     * 表 新增
     * @param model 模型
     * @return ResultWrapper
     */
    @Operation(summary = "新增表")
    @PreAuthorize("hasAuthority('dev_generator_insert')")
    @OperateLogger(description = "新增表",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.INSERT, db = true)
    @Override
    public ResultWrapper<?> insert(GenTableAndColumnModel model) {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        // 演示模式 不允许操作
        //super.demoError();

        // 调用新增方法
        IService.insertAny(model);

        return ResultWrapper.getSuccessResultWrapper(model.getId()).setMsg("新增表成功");
    }

    /**
     * 表 修改
     * @param model 模型
     * @return ResultWrapper
     */
    @Operation(summary = "修改表")
    @PreAuthorize("hasAuthority('dev_generator_update')")
    @OperateLogger(description = "修改表",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.UPDATE, db = true)
    @Override
    public ResultWrapper<?> update(GenTableAndColumnModel model) {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        // 演示模式 不允许操作
        //super.demoError();

        // 调用修改方法
        IService.updateAny(model);

        return ResultWrapper.getSuccessResultWrapperByMsg("修改表成功");
    }


    /**
     * 表 删除
     * @param id ID
     * @return ResultWrapper
     */
    @Operation(summary = "删除表数据")
    @PreAuthorize("hasAuthority('dev_generator_delete')")
    @OperateLogger(description = "删除表数据",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.DELETE, db = true)
    @Override
    public ResultWrapper<?> del(String id){
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        // 演示模式 不允许操作
        //super.demoError();

        try {
            IService.removeByIdAny(id);
        } catch (ServiceException e){
            throw e;
        } catch (Exception e){
            throw new ServiceException(CoreMsg.SQL_EXCEPTION_DELETE);
        }
        return ResultWrapper.getSuccessResultWrapperByMsg("删除表成功");
    }


    /**
     * 表 批量删除
     * @param ids ID 数组
     * @return ResultWrapper
     */
    @Operation(summary = "批量删除表数据")
    @PreAuthorize("hasAuthority('dev_generator_delete')")
    @OperateLogger(description = "批量删除表数据",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.DELETE, db = true)
    @Override
    public ResultWrapper<?> delAll(String ids){
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        // 演示模式 不允许操作
        //super.demoError();
        String[] idArray = Convert.toStrArray(ids);

        try {
            IService.removeByIdsAny(idArray);
        } catch (ServiceException e){
            throw e;
        } catch (Exception e){
            throw new ServiceException(CoreMsg.SQL_EXCEPTION_DELETE);
        }

        return ResultWrapper.getSuccessResultWrapperByMsg("批量删除表成功");
    }

    /**
     * 表 同步
     * @param id ID
     * @return ResultWrapper
     */
    @Operation(summary = "同步数据库表")
    @PreAuthorize("hasAuthority('dev_generator_sync')")
    @OperateLogger(description = "同步数据库表",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.UPDATE, db = true)
    @Override
    public ResultWrapper<?> sync(String id, String fingerprint) {
        GenTableAndColumnModel model = syncModel(id);
        SqlSyncUtil.strategy(model).execute(model, fingerprint);
        return ResultWrapper.getSuccessResultWrapperByMsg("同步成功");
    }

    @Operation(summary = "预览数据库表增量同步")
    @PreAuthorize("hasAuthority('dev_generator_sync')")
    @Override
    public ResultWrapper<?> syncPreview(String id) {
        GenTableAndColumnModel model = syncModel(id);
        return ResultWrapper.getSuccessResultWrapper(SqlSyncUtil.strategy(model).preview(model));
    }

    @GetMapping("/inspect")
    @PreAuthorize("hasAuthority('dev_generator_select')")
    @Operation(summary = "只读检测 MySQL 表结构差异")
    public ResultWrapper<MySqlSyncBuilder.Inspection> inspect(String id) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        return ResultWrapper.getSuccessResultWrapper(inspectTable(readStructure(id)));
    }

    @Autowired
    private InspectionHistory inspectionHistory;

    @Autowired
    private MySqlSyncBuilder mysql;

    public record InspectionRequest(List<String> ids, Boolean archive) {
        // 旧客户端只传 ids。仅显式 true 才写入检测历史。
        public InspectionRequest {
            archive = Boolean.TRUE.equals(archive);
        }

        public InspectionRequest(List<String> ids) {
            this(ids, false);
        }

        public void validate() {
            int min = archive ? 1 : 2;
            if (ids == null || ids.size() < min || ids.size() > 10
                    || ids.stream().anyMatch(id -> id == null || !id.matches("[1-9][0-9]{0,18}"))
                    || ids.stream().distinct().count() != ids.size())
                throw new ServiceException(50174, "请选择 " + min + " 至 10 张不同的表进行结构检测");
        }
    }

    public record InspectionResult(String id, MySqlSyncBuilder.Inspection report, String error, boolean archived) {}

    @PostMapping("/inspectBatch")
    @PreAuthorize("hasAuthority('dev_generator_select')")
    @Operation(summary = "逐表检测 MySQL 结构差异，可保存个人快照")
    public ResultWrapper<List<InspectionResult>> inspectBatch(@RequestBody InspectionRequest request) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        request.validate();
        boolean archive = request.archive() && (!globalProperties.isEnableDemo()
                || UserUtil.SUPER_ADMIN.equals(UserUtil.getUser().getUsername()));
        return ResultWrapper.getSuccessResultWrapper(request.ids().stream().map(id -> {
            try {
                var snapshot = mysql.snapshot(mysqlTable(id));
                if (archive) inspectionHistory.append(id, snapshot);
                return new InspectionResult(id, snapshot.report(), null, archive);
            } catch (ServiceException e) {
                return new InspectionResult(id, null, e.getMessage(), false);
            }
        }).toList());
    }

    @GetMapping("/inspectionHistory")
    @PreAuthorize("hasAuthority('dev_generator_select')")
    public ResultWrapper<List<InspectionHistory.Entry>> inspectionHistory(String tableId, Long before) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        mysqlTable(tableId);
        return ResultWrapper.getSuccessResultWrapper(inspectionHistory.list(tableId, before));
    }

    @GetMapping("/inspectionSnapshot")
    @PreAuthorize("hasAuthority('dev_generator_select')")
    public ResultWrapper<MySqlSyncBuilder.Snapshot> inspectionSnapshot(String tableId, long id) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        mysqlTable(tableId);
        return ResultWrapper.getSuccessResultWrapper(inspectionHistory.read(tableId, id));
    }

    private GenTableAndColumnModel mysqlTable(String id) {
        var model = readStructure(id);
        if (!(SqlSyncUtil.strategy(model) instanceof MySqlSyncBuilder))
            throw new ServiceException(50102, "当前仅支持 MySQL 结构检测与同步");
        return model;
    }

    private SyncBatch batch() {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        return new SyncBatch(mysql, this::mysqlTable);
    }

    public record BatchRequest(List<SyncBatch.Target> tables) {}

    @PostMapping("/syncBatchPreview")
    @PreAuthorize("hasAuthority('dev_generator_sync') and hasAuthority('dev_generator_select')")
    public ResultWrapper<List<SyncBatch.Preview>> syncBatchPreview(@RequestBody BatchRequest request) {
        return ResultWrapper.getSuccessResultWrapper(batch().preview(request.tables()));
    }

    @PostMapping("/syncScript")
    @PreAuthorize("hasAuthority('dev_generator_sync')")
    public ResultWrapper<String> syncScript(@RequestBody BatchRequest request) {
        return ResultWrapper.getSuccessResultWrapper(batch().export(request.tables()));
    }

    @PostMapping("/syncBatch")
    @PreAuthorize("hasAuthority('dev_generator_sync') and hasAuthority('dev_generator_select')")
    @OperateLogger(description = "批量同步数据库表",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.UPDATE, db = true)
    public ResultWrapper<List<SyncBatch.Result>> syncBatch(@RequestBody BatchRequest request) {
        return ResultWrapper.getSuccessResultWrapper(batch().execute(request.tables()));
    }

    private MySqlSyncBuilder.Inspection inspectTable(GenTableAndColumnModel model) {
        if (!(SqlSyncUtil.strategy(model) instanceof MySqlSyncBuilder mysql))
            throw new ServiceException(50102, "当前仅支持 MySQL 结构检测");
        return mysql.inspect(model);
    }

    private GenTableAndColumnModel syncModel(String id) {
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);
        super.demoError();
        return readStructure(id);
    }

    private GenTableAndColumnModel readStructure(String id) {
        GenTableAndColumnModel model = WrapperUtil.transformInstance(IService.get(id), GenTableAndColumnModel.class);
        if (model == null) {
            throw new GeneratorException(GeneratorMsg.EXCEPTION_SYNC_NULL);
        }
        model.setColumnList(iGenTableColumnService.getByTableId(id));
        return model;
    }

    @Operation(summary = "获得当前数据库表")
    @PreAuthorize("hasAuthority('dev_generator_select')")
    @Override
    public ResultWrapper<?> getTables() {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        return ResultWrapper.getSuccessResultWrapper(ImportTableUtil.findTables());
    }


    @Operation(summary = "导入数据库表")
    @PreAuthorize("hasAuthority('dev_generator_import')")
    @OperateLogger(description = "导入数据库表",
            module = ModuleEnum.MODULE_GENERATOR, operationType = OperationTypeEnum.INSERT, db = true)
    @Override
    public ResultWrapper<?> importTables(String tableNames) {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        String[] tableNameArray = Convert.toStrArray(tableNames);
        if(tableNameArray == null){
            // 未选中表，无法导入
            throw new GeneratorException(GeneratorMsg.EXCEPTION_IMPORT_NULL);
        }
        IService.importTables(tableNameArray);
        return ResultWrapper.getSuccessResultWrapperByMsg("导入成功");
    }


    @Operation(summary = "获得数据库类型下 字段类型")
    @Override
    public ResultWrapper<List<String>> getFieldTypes() {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        return ResultWrapper.getSuccessResultWrapper(ImportTableUtil.getFieldTypes());
    }

    @Operation(summary = "获得数据库类型下 全部类型对应Java类型")
    @Override
    public ResultWrapper<Map<String, String>> getJavaFieldTypes() {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        return ResultWrapper.getSuccessResultWrapper(ImportTableUtil.getJavaFieldTypes());
    }

    @Operation(summary = "获得全部类型对应Java类型集合（兜底String 类型）")
    @Override
    public ResultWrapper<Map<String, List<String>>> getJavaFieldTypesBySafety() {
        // 判断代码生成器 是否启用
        GeneratorHandleUtil.judgeGeneratorEnable(super.globalProperties);

        return ResultWrapper.getSuccessResultWrapper(ImportTableUtil.getJavaFieldTypesBySafety());
    }
}
