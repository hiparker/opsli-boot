package org.opsli;

import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.generator.GeneratorAccess;
import org.opsli.modulars.generator.table.web.DesignRelationController;
import org.springframework.web.method.HandlerMethod;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

class GeneratorAccessTest {
    @Test void requirePlatformIdentityBeforeLoadingGeneratorData() throws Exception {
        var gate = new GeneratorAccess();
        var handler = new HandlerMethod(new DesignRelationController(null), "getRelation", String.class);
        try (var users = mockStatic(UserUtil.class)) {
            assertTrue(gate.preHandle(null, null, new HandlerMethod(this, "toString")));
            assertThrows(ServiceException.class, () -> gate.preHandle(null, null, handler));
            var developer = new UserModel();
            developer.setId("11");
            developer.setTenantId("42");
            users.when(UserUtil::getUserBySource).thenReturn(developer);
            assertThrows(ServiceException.class, () -> gate.preHandle(null, null, handler));
            developer.setTenantId("0");
            assertTrue(gate.preHandle(null, null, handler));
            developer.setSwitchTenantId("42");
            assertThrows(ServiceException.class, () -> gate.preHandle(null, null, handler));
            developer.setSwitchTenantId(null);
            developer.setSwitchTenantUserId("99");
            assertThrows(ServiceException.class, () -> gate.preHandle(null, null, handler));
        }
    }
}
