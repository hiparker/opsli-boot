package org.opsli.modulars.search;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.persistence.querybuilder.ListFilterFields;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.table.design.FilterSchema;
import org.opsli.modulars.generator.table.design.TenantModels;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** 业务端只转换条件，不提供生成器入口，不读取列表记录。 */
@ApiRestController("/{ver}/ai/filter")
@PreAuthorize("isAuthenticated()")
public class AiFilterController {
    private static final Pattern SELECT_RULE = Pattern.compile("hasAuthority\\('([a-zA-Z0-9_]+_select)'\\)");
    private final TenantModels models;
    private final GlobalProperties properties;
    private final ObjectFactory<RequestMappingHandlerMapping> mapping;

    public AiFilterController(TenantModels models, GlobalProperties properties,
                              @Qualifier("requestMappingHandlerMapping") ObjectFactory<RequestMappingHandlerMapping> mapping) {
        this.models = models;
        this.properties = properties;
        this.mapping = mapping;
    }

    private FilterSchema authorize(String resource) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !resource.matches("[a-zA-Z]\\w*(/[a-zA-Z]\\w*)?"))
            throw new AccessDeniedException("无权使用该列表的 AI 筛选");
        // 以实际部署的 findPage 和它的权限为准。拒绝未知资源和使用更复杂授权策略的控制器。
        for (var handler : mapping.getObject().getHandlerMethods().values()) {
            if (!handler.getMethod().getName().equals("findPage")) continue;
            var type = handler.getBeanType();
            var route = type.getAnnotation(ApiRestController.class);
            if (route == null || route.value().length != 1
                    || !route.value()[0].equals("/{ver}/" + resource)) continue;
            var filters = ListFilterFields.declarations(type, true);
            var rule = handler.getMethodAnnotation(PreAuthorize.class);
            // 历史模块的路径和权限前缀不一定一致。只接受完全匹配的单一查看权限。
            if (filters == null || rule == null) continue;
            var match = SELECT_RULE.matcher(rule.value());
            if (!match.matches()) continue;
            String permission = match.group(1);
            if (auth.getAuthorities().stream().noneMatch(a -> permission.equals(a.getAuthority()))) continue;
            if (properties.isEnableDemo() && !UserUtil.SUPER_ADMIN.equals(UserUtil.getUser().getUsername()))
                throw new ServiceException(CoreMsg.EXCEPTION_ENABLE_DEMO);
            return new FilterSchema(filters);
        }
        throw new AccessDeniedException("无权使用该列表的 AI 筛选");
    }

    @GetMapping("/capabilities")
    public ResultWrapper<?> capabilities(@RequestParam String resource) {
        authorize(resource);
        return ResultWrapper.getSuccessResultWrapper(models.filterStatus());
    }

    @PostMapping("/parse")
    public ResultWrapper<?> parse(@RequestBody Map<String, Object> input) {
        boolean followUp = input.containsKey("current");
        var keys = followUp ? Set.of("resource", "text", "version", "remote", "current")
                : Set.of("resource", "text", "version", "remote");
        if (!input.keySet().equals(keys)
                || !(input.get("resource") instanceof String resource)
                || !(input.get("text") instanceof String text) || text.isBlank() || text.length() > 300
                || !(input.get("version") instanceof Integer version) || version < 0
                || !(input.get("remote") instanceof Boolean remote))
            throw new ServiceException(50181, "请提供 1 至 300 字的查询描述并确认模型状态");
        var schema = authorize(resource);
        if (followUp) {
            if (!(input.get("current") instanceof Map<?, ?> current))
                throw new ServiceException(50181, "请提供已生效的筛选条件");
            schema = schema.withCurrent(current);
        }
        return ResultWrapper.getSuccessResultWrapper(models.filter(text.strip(), version, remote, schema));
    }
}
