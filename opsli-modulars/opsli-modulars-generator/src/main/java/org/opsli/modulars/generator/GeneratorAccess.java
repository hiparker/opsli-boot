package org.opsli.modulars.generator;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.opsli.core.utils.PlatformAccess;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 在 @ModelAttribute 预载之前检查实际处理器，含模板明细、下载和旧客户端接口。 */
@Configuration(proxyBeanMethods = false)
public class GeneratorAccess implements WebMvcConfigurer, HandlerInterceptor {
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method
                && method.getBeanType().getPackageName().startsWith(GeneratorAccess.class.getPackageName() + ".")) {
            PlatformAccess.requirePlatform();
        }
        return true;
    }
}
