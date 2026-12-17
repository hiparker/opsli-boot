package org.opsli.modulars.system.inbox;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.opsli.api.base.result.ResultWrapper;
import org.opsli.core.log.annotation.OperateLogger;
import org.springframework.stereotype.Component;

@Aspect
@Component
@RequiredArgsConstructor
public class InboxEvents {
    private final InboxService inbox;

    @AfterReturning(value = "execution(* org.opsli..*Controller.delAll(..)) && @annotation(operation)",
            returning = "result", argNames = "operation,result")
    public void batch(OperateLogger operation, ResultWrapper<?> result) {
        if (ResultWrapper.isSuccess(result)) {
            inbox.deliver(null, "batch", "批量删除请求已处理",
                    operation.module().getName() + "已处理你的批量删除请求，请在列表核对结果");
        }
    }

    @AfterReturning(value = "execution(* org.opsli..*Controller.exportExcel(..)) && @annotation(operation)",
            argNames = "operation")
    public void export(JoinPoint point, OperateLogger operation) {
        for (Object arg : point.getArgs()) {
            if (arg instanceof HttpServletResponse response && response.getStatus() == 200) {
                String header = response.getHeader("Content-Disposition");
                if (header != null && header.startsWith("attachment")) {
                    inbox.deliver(null, "export", "Excel 文件已生成",
                            operation.module().getName() + "已生成 Excel 文件，请在浏览器下载记录中查看");
                }
                return;
            }
        }
    }
}
