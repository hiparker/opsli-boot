package org.opsli;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.common.annotation.ApiVersion;
import org.opsli.core.autoconfigure.conf.CorsConfig;
import org.opsli.core.autoconfigure.conf.SecurityConfig;
import org.opsli.core.autoconfigure.conf.SpringWebMvcConfig;
import org.opsli.core.autoconfigure.properties.ApiPathProperties;
import org.opsli.core.autoconfigure.properties.GlobalProperties;
import org.opsli.core.security.service.UidUserDetailDetailServiceImpl;
import org.opsli.core.utils.UserTokenUtil;
import org.opsli.modulars.system.dict.entity.SysDict;
import org.opsli.plugins.redis.RedisPlugin;
import org.opsli.plugins.redis.conf.RedisPluginConfig;
import org.opsli.plugins.security.exception.handler.AccessDeniedHandlerImpl;
import org.opsli.plugins.security.exception.handler.AuthenticationEntryPointImpl;
import org.opsli.plugins.security.properties.AuthProperties;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WebCompatibilityTest {

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({CorsConfig.class, SpringWebMvcConfig.class, ApiPathProperties.class, ProbeController.class,
            SecurityConfig.class, AuthProperties.class, AccessDeniedHandlerImpl.class,
            AuthenticationEntryPointImpl.class, UidUserDetailDetailServiceImpl.class,
            UserTokenUtil.class, GlobalProperties.class, RedisPlugin.class, RedisPluginConfig.class})
    static class TestConfig {}

    @ApiRestController("/{ver}/probe")
    @ApiVersion(1)
    static class ProbeController {
        @GetMapping
        SysDict getDict() {
            var dict = new SysDict();
            dict.setTypeCode("001");
            dict.setCreateTime(new Date(0));
            return dict;
        }
    }

    @Test
    void retainsApiPrefixJsonFormatAndAuthentication() {
        new WebApplicationContextRunner()
                .withUserConfiguration(TestConfig.class)
                .withPropertyValues(
                        "server.servlet.api.path.global-prefix=/api",
                        "opsli.auth.url-exclusion.permit-all[0]=/api/v1/probe",
                        "spring.datasource.dynamic.datasource.master.url=jdbc:h2:mem:web;MODE=MySQL",
                        "spring.datasource.dynamic.datasource.master.driver-class-name=org.h2.Driver",
                        "spring.datasource.dynamic.druid.validation-query=SELECT 1 FROM DUAL")
                .run(context -> {
                    var mvc = MockMvcBuilders.webAppContextSetup(context)
                            .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
                    var request = new MockHttpServletRequest();
                    request.setParameter("T-Authorization", "legacy");
                    assertThat(UserTokenUtil.getRequestToken(request)).isEqualTo("legacy");
                    request.addHeader("T-Authorization", "current");
                    assertThat(UserTokenUtil.getRequestToken(request)).isEqualTo("current");

                    mvc.perform(options("/api/v2/probe")
                                    .header("Origin", "http://localhost:81")
                                    .header("Access-Control-Request-Method", "GET")
                                    .header("Access-Control-Request-Headers", "T-Authorization"))
                            .andExpect(status().isOk())
                            .andExpect(header().string("Access-Control-Allow-Headers", "T-Authorization"));
                    mvc.perform(get("/api/v1/probe").header("Origin", "http://localhost:81"))
                            .andExpect(header().string("Access-Control-Expose-Headers", "Content-Disposition"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.typeCode").value("001"))
                            .andExpect(jsonPath("$.createTime").value("1970-01-01 08:00:00"))
                            .andExpect(jsonPath("$.izApi").doesNotExist());
                    mvc.perform(get("/api/v2/probe"))
                            .andExpect(jsonPath("$.code").value(401))
                            .andExpect(jsonPath("$.typeCode").doesNotExist());
                });
    }
}
