package org.opsli.modulars.search;

import org.opsli.api.base.result.ResultWrapper;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.common.annotation.SmartImport;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.base.controller.BaseRestController;
import org.opsli.core.base.controller.ImportSheet;
import org.opsli.core.base.controller.SmartExcel;
import org.opsli.core.msg.CoreMsg;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.table.design.HeaderMapping;
import org.opsli.modulars.generator.table.design.TenantModels;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.*;

/** 全程使用同一业务资源的导入权限，表头以外的内容不进入模型。 */
@ApiRestController("/{ver}/excel/smart")
@PreAuthorize("isAuthenticated()")
public class SmartImportController {
    private final TenantModels models;
    private final GlobalProperties properties;
    private final ImportTickets tickets;
    private final TransactionTemplate transaction;
    private final ObjectFactory<RequestMappingHandlerMapping> handlers;

    public SmartImportController(TenantModels models, GlobalProperties properties, ImportTickets tickets,
                                 PlatformTransactionManager manager,
                                 @Qualifier("requestMappingHandlerMapping") ObjectFactory<RequestMappingHandlerMapping> handlers) {
        this.models = models;
        this.properties = properties;
        this.tickets = tickets;
        this.transaction = new TransactionTemplate(manager);
        this.handlers = handlers;
    }

    private SmartExcel<?> authorize(String resource) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String permission = resource.toLowerCase(Locale.ROOT).replace('/', '_') + "_import";
        if (!resource.matches("[a-zA-Z]\\w*(/[a-zA-Z]\\w*)?") || auth == null || !auth.isAuthenticated()
                || auth.getAuthorities().stream().noneMatch(a -> permission.equals(a.getAuthority())))
            throw new AccessDeniedException("无权导入该模块");
        if (properties.isEnableDemo() && !UserUtil.SUPER_ADMIN.equals(UserUtil.getUser().getUsername()))
            throw new ServiceException(CoreMsg.EXCEPTION_ENABLE_DEMO);
        for (var handler : handlers.getObject().getHandlerMethods().values()) {
            if (!handler.getMethod().getName().equals("importExcel")) continue;
            var type = handler.getBeanType();
            var schema = type.getAnnotation(SmartImport.class);
            var route = type.getAnnotation(ApiRestController.class);
            if (schema == null || route == null || !Arrays.equals(route.value(), new String[]{"/{ver}/" + resource})) continue;
            var rule = handler.getMethodAnnotation(PreAuthorize.class);
            if (rule != null && rule.value().equals("hasAuthority('" + permission + "')")
                    && handler.createWithResolvedBean().getBean() instanceof BaseRestController<?,?,?> controller)
                return controller.smartExcel(schema.value());
        }
        throw new AccessDeniedException("无权导入该模块");
    }

    @PostMapping("/inspect")
    public ResultWrapper<?> inspect(@RequestParam String resource, @RequestParam MultipartFile file) {
        var excel = authorize(resource);
        return ResultWrapper.getSuccessResultWrapper(Map.of("headers", ImportSheet.headers(file), "columns", excel.columns()));
    }

    @GetMapping("/capabilities")
    public ResultWrapper<?> capabilities(@RequestParam String resource) {
        authorize(resource);
        return ResultWrapper.getSuccessResultWrapper(models.filterStatus());
    }

    private record Input(SmartExcel<?> excel, List<String> headers, List<String> keys, String fingerprint) {}

    private Input input(String resource, MultipartFile file, String mapping, boolean complete) {
        var excel = authorize(resource);
        var headers = ImportSheet.headers(file);
        if (mapping.length() > 4200) throw new ServiceException(50183, "映射格式错误");
        var keys = Arrays.stream(mapping.split(",", -1)).map(k -> "-".equals(k) ? "" : k).toList();
        excel.check(headers, keys, complete);
        return new Input(excel, headers, keys, complete
                ? ImportTickets.fingerprint(resource, file, keys, excel.schema()) : "");
    }

    @PostMapping("/suggest")
    public ResultWrapper<?> suggest(@RequestParam String resource, @RequestParam MultipartFile file,
                                    @RequestParam String mapping, @RequestParam int version, @RequestParam boolean remote) {
        var input = input(resource, file, mapping, false);
        var request = new HeaderMapping(input.headers, Arrays.asList(mapping.split(",", -1)), input.excel.columns());
        return ResultWrapper.getSuccessResultWrapper(models.matchHeaders(version, remote, request));
    }

    @PostMapping("/preview")
    public ResultWrapper<?> preview(@RequestParam String resource, @RequestParam MultipartFile file,
                                    @RequestParam String mapping) {
        var input = input(resource, file, mapping, true);
        var preview = input.excel.scan(file, input.headers, input.keys, false);
        String ticket = preview.invalidRows() == 0 ? tickets.issue(input.fingerprint) : "";
        return ResultWrapper.getSuccessResultWrapper(Map.of("preview", preview, "ticket", ticket));
    }

    @PostMapping("/confirm")
    public ResultWrapper<?> confirm(@RequestParam String resource, @RequestParam MultipartFile file,
                                    @RequestParam String mapping, @RequestParam String ticket) {
        var input = input(resource, file, mapping, true);
        tickets.claim(input.fingerprint, ticket);
        try {
            Integer count = transaction.execute(status -> input.excel.scan(file, input.headers, input.keys, true).total());
            return ResultWrapper.getSuccessResultWrapper(count);
        } catch (RuntimeException ex) {
            tickets.failed(input.fingerprint);
            if (ex instanceof ServiceException service) throw service;
            throw new ServiceException(50183, "整批导入失败，请检查业务约束并重新预检");
        }
    }
}
