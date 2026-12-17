package org.opsli;

import cn.hutool.core.lang.tree.Tree;
import org.junit.jupiter.api.Test;
import org.opsli.api.wrapper.system.menu.MenuModel;
import org.opsli.api.wrapper.system.user.UserModel;
import org.opsli.core.utils.UserUtil;
import org.opsli.modulars.system.menu.web.MenuRestController;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

class MessageMenuTest {
    @Test
    void menuIsOptInAndRechecksAuthoritiesWithoutChangingCachedMenus() {
        var controller = new MenuRestController();
        var user = new UserModel();
        user.setId("1");
        List<MenuModel> cache = List.of();
        var original = SecurityContextHolder.getContext();
        try (var users = mockStatic(UserUtil.class)) {
            users.when(UserUtil::getUser).thenReturn(user);
            users.when(() -> UserUtil.getMenuListByUserId("1")).thenReturn(cache);
            var context = SecurityContextHolder.createEmptyContext();
            SecurityContextHolder.setContext(context);
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("manager", null,
                    List.of(new SimpleGrantedAuthority("system_notice_manage"))));
            assertThat((List<?>)controller.findMenuTree().getData()).isEmpty();
            assertThat(children(controller)).containsExactly("notices","templates","sent","inbox");
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("reader", null, List.of()));
            assertThat(children(controller)).containsExactly("inbox");
            assertThat((List<?>)controller.findMenuTree(false).getData()).isEmpty();
            assertThat(cache).isEmpty();
        } finally {
            SecurityContextHolder.setContext(original);
        }
    }

    private List<String> children(MenuRestController controller) {
        var roots = (List<?>)controller.findMenuTree(true).getData();
        assertThat(roots).hasSize(1);
        var root = (Tree<?>)roots.getFirst();
        assertThat(root.get("path")).isEqualTo("/messages");
        return root.getChildren().stream().map(child -> (String)child.get("path")).toList();
    }
}
