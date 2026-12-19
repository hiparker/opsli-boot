package org.opsli.plugins.generator.strategy.create;

import org.opsli.common.exception.ServiceException;
import org.opsli.modulars.generator.column.wrapper.GenTableColumnModel;
import org.opsli.modulars.generator.logs.wrapper.GenBuilderModel;

import java.util.List;
import java.util.Set;

/** 仅对内置 React Form 模板生成一层明细；所有 Java 标识符由元数据校验后生成。 */
final class RelationTemplate {
    private RelationTemplate() {}

    private static final Set<String> RESERVED = Set.of("id", "version", "tenant_id", "deleted", "org_ids",
            "create_by", "create_time", "update_by", "update_time", "ts");
    private static ServiceException invalid(String reason) {
        return new ServiceException(50149, reason);
    }

    private static GenTableColumnModel primary(GenBuilderModel data) {
        var keys = data.getModel().getColumnList().stream().filter(c -> "1".equals(c.getIzPk())).toList();
        if (keys.size() != 1 || !"id".equals(keys.getFirst().getFieldName()))
            throw invalid("主表和子表都需要单列 id 主键");
        return keys.getFirst();
    }

    static void validate(GenBuilderModel data) {
        var child = data.getChild();
        if (!Set.of("2050101000000000100", "2050101000000000200").contains(data.getTemplateId()))
            throw invalid("主子表请选择内置 ReactArcoDesign 或 ReactAntDesign 模板");
        if (data.getSubModuleName() == null || !data.getSubModuleName().matches("[a-z][a-z0-9]*")
                || data.getModuleName() == null || !data.getModuleName().matches("[a-z][a-z0-9]*")
                || data.getPackageName() == null || !data.getPackageName().matches("[A-Za-z_]\\w*(\\.[A-Za-z_]\\w*)*"))
            throw invalid("主子表需要有效的包路径、模块名和子模块名");
        var key = primary(data);
        primary(child);
        String fk = data.getForeignKey();
        if (fk == null || !fk.matches("[a-z][a-z0-9_]*") || RESERVED.contains(fk))
            throw invalid("请选择业务关联字段，不能使用主键或系统字段");
        var field = child.getModel().getColumnList().stream().filter(c -> fk.equals(c.getFieldName()))
                .findFirst().orElseThrow(() -> invalid("子表关联字段已变更，请重新选择"));
        if (!"String".equals(field.getJavaType()) || !key.getFieldType().equalsIgnoreCase(field.getFieldType())
                || !Set.of("bigint","varchar","char").contains(field.getFieldType().toLowerCase(java.util.Locale.ROOT))
                || (!"bigint".equalsIgnoreCase(key.getFieldType()) && key.getFieldLength() != null
                    && (field.getFieldLength() == null || field.getFieldLength() < key.getFieldLength())))
            throw invalid("外键必须与主表 id 类型匹配，Java 类型应为 String");
        if (child.getModel().getColumnList().stream().noneMatch(c -> !RESERVED.contains(c.getFieldName())
                && !fk.equals(c.getFieldName()) && "1".equals(c.getIzShowForm())))
            throw invalid("请至少为子表配置一个可编辑的业务字段");
        field.setIzShowForm("0");
        field.setIzShowList("0");
    }

    static void combine(GenBuilderModel data, List<CodePreview.Source> files, List<CodePreview.Source> children) {
        String parent = data.getModel().getTableHumpName();
        String child = data.getChild().getModel().getTableHumpName();
        if (parent.equalsIgnoreCase(child) || !parent.matches("[A-Za-z]\\w*") || !child.matches("[A-Za-z]\\w*"))
            throw invalid("主子表的 Java 类名必须合法且不同");
        String path = data.getModuleName() + "." + data.getSubModuleName();
        String pkg = data.getPackageName() + "." + path;
        String key = data.getChild().getModel().getColumnList().stream()
                .filter(c -> data.getForeignKey().equals(c.getFieldName())).findFirst().orElseThrow().getFieldHumpName();
        String suffix = Character.toUpperCase(key.charAt(0)) + key.substring(1);
        int count = 0;
        for (int i = 0; i < files.size(); i++) {
            var source = files.get(i);
            if (!source.path().endsWith("/" + parent + "ServiceImpl.java")) continue;
            int end = source.content().lastIndexOf('}');
            if (end < 0) throw invalid("主表服务模板不完整");
            String guard = GUARD.replace("@PKG@",pkg).replace("@P@",parent).replace("@C@",child)
                    .replace("@FK@",data.getForeignKey());
            files.set(i, new CodePreview.Source(source.path(), source.content().substring(0,end) + guard + "}\n"));
            count++;
        }
        if (count != 1 || children.size() != 8) throw invalid("请检查 React 模板的后端文件");
        for (var source : children) {
            if (source.path().endsWith("/" + child + "RestApi.java")) continue;
            if (source.path().endsWith("/" + child + "RestController.java")) {
                String controller = CONTROLLER.replace("@PKG@",pkg).replace("@P@",parent).replace("@C@",child)
                        .replace("@KEY@",suffix).replace("@FK@",data.getForeignKey()).replace("@PATH@",path)
                        .replace("@URL@",path.replace('.', '/')).replace("@PERM@",path.replace('.', '_'));
                files.add(new CodePreview.Source(source.path(), controller));
            } else files.add(source);
        }
    }

    private static final String GUARD = """
                @Autowired
                private @PKG@.mapper.@C@Mapper details;

                @Override
                @Transactional(rollbackFor = Exception.class)
                public boolean delete(String id) {
                    return deleteAll(new String[]{id});
                }

                @Override
                @Transactional(rollbackFor = Exception.class)
                public boolean delete(@P@Model model) {
                    return model != null && delete(model.getId());
                }

                @Override
                @Transactional(rollbackFor = Exception.class)
                public boolean deleteAll(java.util.Collection<@P@Model> models) {
                    return models != null && deleteAll(models.stream().map(@P@Model::getId).toArray(String[]::new));
                }

                @Override
                @Transactional(rollbackFor = Exception.class)
                public boolean deleteAll(String[] ids) {
                    if (ids == null || ids.length == 0) return false;
                    var rows = findList(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<@P@>()
                            .select("id").in("id", (Object[]) ids).orderByAsc("id").last("FOR UPDATE"));
                    if (!rows.stream().map(@P@::getId).collect(java.util.stream.Collectors.toSet())
                            .equals(new java.util.HashSet<>(java.util.Arrays.asList(ids))))
                        throw new org.opsli.common.exception.ServiceException(50150, "主记录不存在或不可访问");
                    // 先锁主表，再以当前读检查所有有效明细，避免沿用事务中较早的快照。
                    if (!details.selectList(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<@PKG@.entity.@C@>()
                            .select("id").in("@FK@", (Object[]) ids).last("LIMIT 1 FOR UPDATE")).isEmpty())
                        throw new org.opsli.common.exception.ServiceException(50151, "请先删除关联明细");
                    return super.deleteAll(ids);
                }
            """;

    private static final String CONTROLLER = """
            package @PKG@.web;

            import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
            import org.opsli.api.base.result.ResultWrapper;
            import org.opsli.api.wrapper.@PATH@.@C@Model;
            import org.opsli.common.annotation.ApiRestController;
            import org.opsli.common.exception.ServiceException;
            import org.opsli.core.base.controller.BaseRestController;
            import org.opsli.core.persistence.Page;
            import @PKG@.entity.@C@;
            import @PKG@.entity.@P@;
            import @PKG@.service.I@C@Service;
            import @PKG@.service.I@P@Service;
            import org.springframework.beans.factory.annotation.Autowired;
            import org.springframework.security.access.prepost.PreAuthorize;
            import org.springframework.transaction.annotation.Transactional;
            import org.springframework.web.bind.annotation.*;

            @ApiRestController("/{ver}/@URL@/details/{owner}")
            public class @C@RestController extends BaseRestController<@C@, @C@Model, I@C@Service> {
                @Autowired private I@P@Service parents;

                private void requireParent(String owner, boolean lock) {
                    var query = new QueryWrapper<@P@>().select("id").eq("id", owner);
                    if (lock) query.last("FOR UPDATE");
                    var rows = parents.findList(query);
                    if (rows.isEmpty() || !owner.equals(rows.getFirst().getId()))
                        throw new ServiceException(50150, "主记录不存在或不可访问");
                }

                // 禁用基类按任意 id 预载的模型，所有查询都须带上主记录。
                @Override
                public @C@Model get(String id) {
                    return null;
                }

                private @C@ requireDetail(String owner, String id, boolean lock) {
                    if (id == null || id.isBlank()) throw new ServiceException(50150, "缺少明细编号");
                    var query = new QueryWrapper<@C@>().eq("@FK@", owner).eq("id", id);
                    if (lock) query.select("id").last("FOR UPDATE");
                    var rows = IService.findList(query);
                    if (rows.isEmpty() || !id.equals(rows.getFirst().getId()))
                        throw new ServiceException(50150, "明细不存在或不属于当前主记录");
                    return rows.getFirst();
                }

                @GetMapping("/findPage")
                @PreAuthorize("hasAuthority('@PERM@_select')")
                public ResultWrapper<?> findPage(@PathVariable String owner, Integer pageNo, Integer pageSize) {
                    requireParent(owner, false);
                    var page = new Page<@C@, @C@Model>(pageNo, pageSize);
                    page.setQueryWrapper(new QueryWrapper<@C@>().eq("@FK@", owner).orderByDesc("id"));
                    return ResultWrapper.getSuccessResultWrapper(IService.findPage(page).getPageData());
                }

                @GetMapping("/get")
                @PreAuthorize("hasAuthority('@PERM@_select')")
                public ResultWrapper<?> detail(@PathVariable String owner, @RequestParam String id) {
                    requireParent(owner, false);
                    return ResultWrapper.getSuccessResultWrapper(requireDetail(owner, id, false));
                }

                @PostMapping("/insert")
                @PreAuthorize("hasAuthority('@PERM@_select') and hasAuthority('@PERM@_insert')")
                @Transactional(rollbackFor = Exception.class)
                public ResultWrapper<?> insert(@PathVariable String owner, @RequestBody @C@Model row) {
                    demoError();
                    requireParent(owner, true);
                    if (!owner.equals(row.get@KEY@())) throw new ServiceException(50150, "明细归属与主记录不符");
                    row.set@KEY@(owner);
                    row.setIzManual(false);
                    row.setVersion(null);
                    if (IService.insert(row) == null) throw new ServiceException(50150, "明细新增失败");
                    return ResultWrapper.getSuccessResultWrapperByMsg("新增成功");
                }

                @PostMapping("/update")
                @PreAuthorize("hasAuthority('@PERM@_select') and hasAuthority('@PERM@_update')")
                @Transactional(rollbackFor = Exception.class)
                public ResultWrapper<?> update(@PathVariable String owner, @RequestBody @C@Model row) {
                    demoError();
                    requireParent(owner, true);
                    requireDetail(owner, row.getId(), true);
                    if (!owner.equals(row.get@KEY@())) throw new ServiceException(50150, "明细归属与主记录不符");
                    row.set@KEY@(owner);
                    row.setIzManual(false);
                    IService.update(row);
                    return ResultWrapper.getSuccessResultWrapperByMsg("修改成功");
                }

                @PostMapping("/del")
                @PreAuthorize("hasAuthority('@PERM@_select') and hasAuthority('@PERM@_delete')")
                @Transactional(rollbackFor = Exception.class)
                public ResultWrapper<?> del(@PathVariable String owner, @RequestParam String id) {
                    demoError();
                    requireParent(owner, true);
                    requireDetail(owner, id, true);
                    if (!IService.delete(id)) throw new ServiceException(50150, "明细删除失败");
                    return ResultWrapper.getSuccessResultWrapperByMsg("删除成功");
                }
            }
            """;
}
