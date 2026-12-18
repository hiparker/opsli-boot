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
package org.opsli.modulars.generator.logs.service.impl;

import org.opsli.modulars.generator.template.service.IGenTemplateService;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;
import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.apache.commons.lang3.StringUtils;
import org.opsli.api.base.result.ResultWrapper;
import org.opsli.api.web.system.menu.MenuApi;
import org.opsli.api.wrapper.system.menu.MenuFullModel;
import org.opsli.common.utils.WrapperUtil;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.base.service.impl.CrudServiceImpl;
import org.opsli.plugins.generator.exception.GeneratorException;
import org.opsli.plugins.generator.msg.GeneratorMsg;
import org.opsli.plugins.generator.strategy.create.CodeBuilder;
import org.opsli.core.persistence.Page;
import org.opsli.core.persistence.querybuilder.GenQueryBuilder;
import org.opsli.core.persistence.querybuilder.QueryBuilder;
import org.opsli.modulars.generator.column.service.IGenTableColumnService;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.importable.mapper.MySQLDatabaseTableMapper;
import org.opsli.modulars.generator.logs.entity.GenLogs;
import org.opsli.modulars.generator.logs.mapper.GenLogsMapper;
import org.opsli.modulars.generator.logs.service.IGenLogsService;
import org.opsli.modulars.generator.logs.service.GenerationIndex;
import org.opsli.modulars.generator.logs.service.GenerationHistory;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;
import org.opsli.modulars.generator.logs.wrapper.GenLogsModel;
import org.opsli.plugins.generator.strategy.create.CodePreview;
import org.opsli.modulars.generator.logs.service.BatchSelection;
import org.opsli.modulars.generator.logs.service.GenerationBatch;
import org.opsli.modulars.generator.table.entity.GenTable;
import org.opsli.modulars.generator.table.service.IGenTableService;
import org.opsli.modulars.generator.table.wrapper.GenTableAndColumnModel;
import org.opsli.modulars.generator.table.wrapper.GenTableModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.servlet.http.HttpServletResponse;
import java.util.List;


/**
 * 代码生成器 - 日志 接口实现类
 *
 * @author Pace
 * @date 2020-09-16 17:34
 */
@Lazy(false)
@Service
public class GenLogsServiceImpl extends CrudServiceImpl<GenLogsMapper, GenLogs, GenLogsModel>
        implements IGenLogsService {

    @Autowired(required = false)
    private GenLogsMapper mapper;
    @Autowired
    private IGenTableService iGenTableService;
    @Autowired
    private IGenTableColumnService iGenTableColumnService;
    @Autowired
    private MenuApi menuApi;
    @Autowired
    private MySQLDatabaseTableMapper databaseMapper;
    @Autowired
    private GenerationHistory history;
    @Autowired
    private GenerationIndex index;
    @Autowired
    private IGenTemplateService templates;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delByTableId(String tableId) {
        QueryBuilder<GenLogs> queryBuilder =
                new GenQueryBuilder<>();
        QueryWrapper<GenLogs> wrapper = queryBuilder.build();
        wrapper.eq("table_id", tableId);
        super.remove(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delByTableIds(String[] tableIds) {
        if(tableIds != null){
            for (String tableId : tableIds) {
                QueryBuilder<GenLogs> queryBuilder =
                        new GenQueryBuilder<>();
                QueryWrapper<GenLogs> wrapper = queryBuilder.build();
                wrapper.eq("table_id", tableId);
                super.remove(wrapper);
            }
        }
    }

    @Override
    public GenLogsModel getByTableId(String tableId) {
        QueryBuilder<GenLogs> queryBuilder =
                new GenQueryBuilder<>();
        QueryWrapper<GenLogs> wrapper = queryBuilder.build();
        wrapper.eq("table_id", tableId).orderByDesc("update_time", "id");

        GenLogsModel model = null;
        Page<GenLogs, GenLogsModel> page = new Page<>(1,1);
        page.setQueryWrapper(wrapper);
        page = this.findPage(page);
        if(page != null && CollUtil.isNotEmpty(page.getList())){
            model = page.getList().get(0);
        }

        return model;
    }

    private void normalize(GenLogsModel model) {
        if(model == null){
            // 生成失败，数据为空
            throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_NULL);
        }
        if (StringUtils.isBlank(model.getId())) {
            model.setVersion(null);
        }
        // 强制设置为小写 保持权限统一
        model.setModuleName(null==model.getModuleName()
                ?null:model.getModuleName().toLowerCase());
        model.setSubModuleName(null==model.getSubModuleName()
                ?null:model.getSubModuleName().toLowerCase());
    }

    @Override
    @Transactional(readOnly = true)
    public CodePreview preview(GenLogsModel model) {
        normalize(model);
        return index.compare(model, CodeBuilder.INSTANCE.render(prepare(model), null));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createReviewed(GenLogsModel model, String stamp, String fingerprint, String selected,
                               HttpServletResponse response) {
        normalize(model);
        if (StringUtils.isBlank(stamp) || StringUtils.isBlank(fingerprint)) {
            throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_STALE);
        }
        checkTarget(model);
        var preview = CodeBuilder.INSTANCE.render(prepare(model), stamp);
        var files = preview.select(fingerprint, selected);
        if (save(model) == null) throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_NULL);
        history.append(model, preview.stamp(), files);
        CodeBuilder.INSTANCE.download(preview.stamp(), files, response);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BatchSelection.Defaults> batchDefaults(BatchSelection selection) {
        var ids = selection.ids();
        var tables = new HashMap<String, GenTable>();
        for (var table : iGenTableService.findList(new QueryWrapper<GenTable>().in("id", ids)))
            tables.put(table.getId(), table);
        for (int i = 0; i < ids.size(); i++) {
            var item = selection.tables().get(i);
            var table = tables.get(item.id());
            if (table == null || !item.tableType().equals(table.getTableType())
                    || !table.getTableName().equals(item.tableName()))
                throw new ServiceException(50171, "第 " + (i + 1)
                        + " 张表已变更或不可用，请移除后重新选择");
        }

        // 旧库可能有重复记录，保持与 getByTableId 相同的最新版本判定。
        var latest = new HashMap<String, GenLogs>();
        for (var log : findList(new QueryWrapper<GenLogs>().in("table_id", ids).orderByDesc("update_time", "id")))
            latest.putIfAbsent(log.getTableId(), log);
        return ids.stream().map(id -> new BatchSelection.Defaults(id, tables.get(id).getComments(),
                latest.containsKey(id) ? WrapperUtil.transformInstance(latest.get(id), GenLogsModel.class) : null))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CodePreview> previewBatch(GenerationBatch batch) {
        return renderBatch(batch, batch.models(false), false);
    }

    private List<CodePreview> renderBatch(GenerationBatch batch, List<GenLogsModel> models, boolean generating) {
        var result = new ArrayList<CodePreview>();
        var folders = new HashSet<String>();
        long size = 0;
        for (int i = 0; i < models.size(); i++) {
            var model = models.get(i);
            var builder = prepare(model);
            var template = templates.get(model.getTemplateId());
            if (template == null || !model.getTableType().equals(template.getTableType())
                    || !model.getTableType().equals(builder.getModel().getTableType()))
                throw new ServiceException(50162, "模板与表类型不匹配，请重新选择");
            String folder = builder.getModel().getTableName();
            if (!folder.matches("[a-zA-Z0-9_]{1,64}") || !folders.add(folder.toLowerCase(Locale.ROOT)))
                throw new ServiceException(50168, "表名重复或无法用作目录");
            String stamp = generating ? batch.selections().get(i).stamp() : null;
            var preview = batch.bind(i, CodeBuilder.INSTANCE.render(builder, stamp));
            for (var file : preview.files()) size += file.content().getBytes(StandardCharsets.UTF_8).length;
            if (size > 8 * 1024 * 1024) throw new ServiceException(50169, "预览总量超过 8 MiB，请分批生成");
            result.add(generating ? preview : index.compare(model, preview));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<CodePreview.Source> createBatch(GenerationBatch batch) {
        var models = batch.models(true);
        // 固定锁顺序，同一批的所有检查和写入在同一事务内完成。
        for (String id : models.stream().map(GenLogsModel::getTableId).sorted().toList()) {
            var rows = iGenTableService.findList(new QueryWrapper<GenTable>().select("id").eq("id", id).last("FOR UPDATE"));
            if (CollUtil.isEmpty(rows)) throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_TABLE_NULL);
        }
        var previews = renderBatch(batch, models, true);
        var selected = new ArrayList<List<CodePreview.Source>>();
        for (int i = 0; i < models.size(); i++) {
            var selection = batch.selections().get(i);
            var model = models.get(i);
            var last = verifyLog(model);
            // 跳过的表不执行 save，需在此核对版本，其余表仍由更新时的乐观锁校验。
            if (Boolean.TRUE.equals(selection.skip()) && last != null
                    && !model.getVersion().equals(last.getVersion()))
                throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
            selected.add(selection.resolve(previews.get(i)));
        }
        if (selected.stream().allMatch(List::isEmpty))
            throw new ServiceException(50166, "请至少选择一个文件");
        var files = new ArrayList<CodePreview.Source>();
        for (int i = 0; i < models.size(); i++) {
            if (selected.get(i).isEmpty()) continue;
            var model = models.get(i);
            var folder = iGenTableService.get(model.getTableId()).getTableName();
            if (save(model) == null) throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_NULL);
            history.append(model, previews.get(i).stamp(), selected.get(i));
            for (var source : selected.get(i))
                files.add(new CodePreview.Source(folder + "/" + source.path(), source.content()));
        }
        return files;
    }

    private void checkTarget(GenLogsModel model) {
        // 首次生成尚无日志行可锁，先锁定所属表的元数据，再检查是否已被其他请求创建。
        if (StringUtils.isBlank(model.getId())) {
            var rows = iGenTableService.findList(new QueryWrapper<GenTable>()
                    .select("id").eq("id", model.getTableId()).last("FOR UPDATE"));
            if (CollUtil.isEmpty(rows)) throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_TABLE_NULL);
        }
        verifyLog(model);
    }

    private GenLogsModel verifyLog(GenLogsModel model) {
        GenLogsModel last = getByTableId(model.getTableId());
        if (last == null ? StringUtils.isNotBlank(model.getId()) : !last.getId().equals(model.getId())) {
            throw new ServiceException(CoreMsg.SQL_EXCEPTION_UPDATE_CONFLICT);
        }
        return last;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(GenLogsModel model, HttpServletResponse response) {
        normalize(model);
        checkTarget(model);
        if (StringUtils.isNotBlank(model.getChildTableId()) || StringUtils.isNotBlank(model.getForeignKey()))
            throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_STALE);
        GenLogsModel saved = save(model);
        if (saved != null) {
            var preview = CodeBuilder.INSTANCE.render(prepare(saved), null);
            history.append(saved, preview.stamp(), preview.files());
            CodeBuilder.INSTANCE.download(preview.stamp(), preview.files(), response);
        }
    }

    private GenBuilderModel prepare(GenLogsModel saveModel) {
        var parent = prepareTable(saveModel, saveModel.getTableId());
        if (StringUtils.isNotBlank(saveModel.getChildTableId()) || StringUtils.isNotBlank(saveModel.getForeignKey())) {
            if (StringUtils.isAnyBlank(saveModel.getChildTableId(), saveModel.getForeignKey())
                    || saveModel.getTableId().equals(saveModel.getChildTableId()))
                throw new ServiceException(50149, "请选择不同的子表和有效的关联字段");
            var child = prepareTable(saveModel, saveModel.getChildTableId());
            child.setTableId(saveModel.getChildTableId());
            child.setCodeTitle(saveModel.getCodeTitle() + "明细");
            child.setChild(null);
            parent.setChild(child);
            parent.setForeignKey(saveModel.getForeignKey());
        }
        return parent;
    }

    private GenBuilderModel prepareTable(GenLogsModel saveModel, String tableId) {
        GenTableModel genTableModel = iGenTableService.get(tableId);
        if(genTableModel == null){
            // 生成失败，暂无表数据
            throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_TABLE_NULL);
        }

        GenTableAndColumnModel currTableModel = WrapperUtil.transformInstance(
                genTableModel, GenTableAndColumnModel.class
        );
        List<GenTableColumnModel> columnModelList = iGenTableColumnService.
                getByTableId(currTableModel.getId());
        if(columnModelList == null || columnModelList.isEmpty()){
            // 生成失败，暂无表字段
            throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_FIELD_NULL);
        }


        // 仅排除隐藏且由数据库维护的时间戳，避免生成客户端无法填写的必填字段。
        if ("mysql".equalsIgnoreCase(currTableModel.getJdbcType())) {
            var timestamps = databaseMapper.findManagedTimestamps(currTableModel.getTableName());
            columnModelList.removeIf(field -> managedTimestamp(field, timestamps));
        }
        // 赋值表字段
        currTableModel.setColumnList(columnModelList);

        // 生成代码
        GenBuilderModel builderModel = WrapperUtil.transformInstance(
                saveModel, GenBuilderModel.class
        );
        builderModel.setModel(currTableModel);
        return builderModel;
    }

    static boolean managedTimestamp(GenTableColumnModel field, List<String> names) {
        return ("timestamp".equalsIgnoreCase(field.getFieldType()) || "datetime".equalsIgnoreCase(field.getFieldType()))
                && names.contains(field.getFieldName()) && !"1".equals(field.getIzShowForm())
                && !"1".equals(field.getIzShowList()) && !"1".equals(field.getIzPk())
                && StringUtils.isBlank(field.getValidateType()) && StringUtils.isBlank(field.getQueryType());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean createMenu(String menuParentId, String tableId) {
        if(StringUtils.isEmpty(menuParentId)){
            // 上级菜单不可为空
            throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_MENU_PARENT_NULL);
        }

        GenLogsModel byTableId = this.getByTableId(tableId);
        if(byTableId == null){
            // 生成菜单失败，请先 生成代码
            throw new GeneratorException(GeneratorMsg.EXCEPTION_CREATE_MENU_CODE_NULL);
        }

        // 完整新增菜单
        MenuFullModel menuFullModel = new MenuFullModel();
        menuFullModel.setParentId(menuParentId);
        menuFullModel.setTitle(byTableId.getCodeTitle());
        menuFullModel.setModuleName(byTableId.getModuleName());
        menuFullModel.setSubModuleName(byTableId.getSubModuleName());
        ResultWrapper<?> insertRet = menuApi.saveMenuByFull(menuFullModel);

        return ResultWrapper.isSuccess(insertRet);
    }


}


