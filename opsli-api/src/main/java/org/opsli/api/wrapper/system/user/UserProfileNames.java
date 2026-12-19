package org.opsli.api.wrapper.system.user;

import java.util.List;

/** 当前身份的展示名称，角色编码和数据权限仍由原接口提供。 */
public record UserProfileNames(List<String> roleNames, List<String> orgNames) {
}
