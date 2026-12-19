package org.opsli.core.utils;

import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.common.exception.ServiceException;

/** 平台身份只限定开发工具的使用范围，具体操作仍需对应功能权限。 */
public final class PlatformAccess {
    private PlatformAccess() {}

    public static boolean isPlatform(UserModel source) {
        return source != null && source.getId() != null && !source.getId().isBlank()
                && TenantUtil.SUPER_ADMIN_TENANT_ID.equals(source.getTenantId())
                && (source.getSwitchTenantId() == null || source.getSwitchTenantId().isBlank())
                && (source.getSwitchTenantUserId() == null || source.getSwitchTenantUserId().isBlank());
    }

    public static UserModel requirePlatform() {
        var source = UserUtil.getUserBySource();
        if (!isPlatform(source)) throw new ServiceException(100210, "仅平台开发人员可使用开发工具");
        return source;
    }

    public static boolean developerPermission(String permission) {
        return permission != null && (permission.startsWith("dev_generator_")
                || permission.startsWith("generator_template_"));
    }
}
