package org.opsli.modulars.system.inbox;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.opsli.api.base.result.ResultWrapper;
import org.opsli.api.web.system.inbox.InboxApi;
import org.opsli.common.annotation.ApiRestController;
import org.springframework.security.access.prepost.PreAuthorize;

import static org.opsli.api.base.result.ResultWrapper.getSuccessResultWrapper;

@Tag(name = "个人消息中心")
@ApiRestController("/{ver}/system/inbox")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class InboxController implements InboxApi {
    private final InboxService inbox;

    @GetMapping(value = "/stream", produces = "text/event-stream")
    public SseEmitter stream(HttpServletRequest request, HttpServletResponse response) {
        // Keep authentication for the final MVC async dispatch only, without creating an HTTP session.
        new RequestAttributeSecurityContextRepository().saveContext(SecurityContextHolder.getContext(), request, response);
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-store");
        return inbox.subscribe();
    }

    @Override
    public ResultWrapper<Long> unread() {
        return getSuccessResultWrapper(inbox.unread());
    }

    @Override
    public ResultWrapper<InboxPage> page(int page, boolean unread, int size) {
        return getSuccessResultWrapper(inbox.page(page, unread, size));
    }

    @Override
    public ResultWrapper<Integer> read(long id) {
        return getSuccessResultWrapper(inbox.markRead(id, false));
    }

    @Override
    public ResultWrapper<Integer> readAll(long through) {
        return getSuccessResultWrapper(inbox.markRead(through, true));
    }

    @Override
    public ResultWrapper<Integer> delete(long id) {
        return getSuccessResultWrapper(inbox.delete(id));
    }
}
