package org.opsli.api.web.system.inbox;

import org.opsli.api.base.result.ResultWrapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

public interface InboxApi {
    record Message(String id, String category, String title, String content, String createdAt, boolean read) {}
    record InboxPage(List<Message> rows, long total) {}

    @GetMapping("/unread")
    ResultWrapper<Long> unread();

    @GetMapping("/page")
    ResultWrapper<InboxPage> page(@RequestParam(value = "page", defaultValue = "1") int page,
                                 @RequestParam(value = "unread", defaultValue = "false") boolean unread,
                                 @RequestParam(value = "size", defaultValue = "5") int size);

    @PostMapping("/read")
    ResultWrapper<Integer> read(@RequestParam("id") long id);

    @PostMapping("/read-all")
    ResultWrapper<Integer> readAll(@RequestParam("through") long through);

    @PostMapping("/delete")
    ResultWrapper<Integer> delete(@RequestParam("id") long id);
}
