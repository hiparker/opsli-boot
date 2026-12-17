package org.opsli;

import org.junit.jupiter.api.Test;
import org.opsli.core.filters.interceptor.UserAuthInterceptor;
import org.opsli.core.holder.UserContextHolder;
import org.opsli.core.utils.UserTokenUtil;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

class AsyncUserContextTest {
    @Test
    void asyncHandoffClearsOriginalThreadAndNewRequestsUseOnlyTheirOwnCredentials() {
        var auth = new UserAuthInterceptor();
        var stream = new MockHttpServletRequest("GET", "/system/inbox/stream");
        var next = new MockHttpServletRequest("GET", "/system/user/getInfo");
        var response = new MockHttpServletResponse();
        var handler = new Object();
        try (var tokens = mockStatic(UserTokenUtil.class)) {
            tokens.when(() -> UserTokenUtil.getRequestToken(stream)).thenReturn("reader");
            tokens.when(() -> UserTokenUtil.getRequestToken(next)).thenReturn("publisher");
            auth.preHandle(stream, response, handler);
            assertThat(UserContextHolder.getToken()).contains("reader");
            auth.afterConcurrentHandlingStarted(stream, response, handler);
            assertThat(UserContextHolder.THREAD_LOCAL.get()).isNull();

            UserContextHolder.setToken("stale");
            auth.preHandle(next, response, handler);
            assertThat(UserContextHolder.getToken()).contains("publisher");
            auth.afterCompletion(next, response, handler, null);
            assertThat(UserContextHolder.THREAD_LOCAL.get()).isNull();

            auth.preHandle(stream, response, handler);
            assertThat(UserContextHolder.getToken()).contains("reader");
            auth.afterCompletion(stream, response, handler, new IllegalStateException("disconnect"));
            assertThat(UserContextHolder.THREAD_LOCAL.get()).isNull();
        } finally {
            UserContextHolder.clear();
        }
    }
}
