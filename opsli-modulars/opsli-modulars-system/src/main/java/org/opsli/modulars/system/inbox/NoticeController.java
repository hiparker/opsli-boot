package org.opsli.modulars.system.inbox;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.opsli.api.base.result.ResultWrapper;
import org.opsli.api.web.system.inbox.NotificationSender.*;
import org.opsli.common.annotation.ApiRestController;
import org.opsli.modulars.system.inbox.NoticeService.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static org.opsli.api.base.result.ResultWrapper.getSuccessResultWrapper;

@Tag(name = "通知公告管理")
@ApiRestController("/{ver}/system/notice")
@PreAuthorize("hasAuthority('system_notice_manage')")
@RequiredArgsConstructor
public class NoticeController {
    private final NoticeService notices;

    @GetMapping("/list")
    public ResultWrapper<Page<Document>> list(@RequestParam("state") String state,
            @RequestParam(value="q", defaultValue="") String q, @RequestParam("page") int page) {
        return getSuccessResultWrapper(notices.list(state, q, page));
    }

    @GetMapping("/records")
    public ResultWrapper<Page<Sent>> records(@RequestParam(value="state", defaultValue="sent") String state,
            @RequestParam(value="q", defaultValue="") String q, @RequestParam(value="page", defaultValue="1") int page) {
        return getSuccessResultWrapper(notices.records(state, q, page));
    }

    @GetMapping("/options")
    public ResultWrapper<Page<Option>> options(@RequestParam("type") String type,
            @RequestParam(value="q", defaultValue="") String q, @RequestParam("page") int page,
            @RequestParam(value="ids", required=false) List<String> ids) {
        return getSuccessResultWrapper(notices.options(type, q, page, ids));
    }

    @PostMapping("/resolve")
    public ResultWrapper<Text> resolve(@RequestBody Request request) {
        return getSuccessResultWrapper(notices.resolve(request));
    }

    @PostMapping("/save")
    public ResultWrapper<String> save(@RequestBody Document doc) {
        return getSuccessResultWrapper(notices.save(doc));
    }

    @PostMapping("/delete")
    public ResultWrapper<Void> delete(@RequestParam("id") String id, @RequestParam("version") int version) {
        notices.remove(id, version);
        return getSuccessResultWrapper();
    }

    @GetMapping("/preview")
    public ResultWrapper<Preview> preview(@RequestParam("id") String id, @RequestParam("version") int version) {
        return getSuccessResultWrapper(notices.preview(id, version));
    }

    @PostMapping("/publish")
    public ResultWrapper<Delivery> publish(@RequestParam("id") String id, @RequestParam("version") int version,
                                            @RequestParam("fingerprint") String fingerprint) {
        return getSuccessResultWrapper(notices.publish(id, version, fingerprint));
    }

    @PostMapping("/send")
    public ResultWrapper<Delivery> send(@RequestBody Request request) {
        return getSuccessResultWrapper(notices.send(request));
    }

    @PostMapping("/withdraw")
    public ResultWrapper<Void> withdraw(@RequestParam("id") String id, @RequestParam("version") int version) {
        notices.withdraw(id, version);
        return getSuccessResultWrapper();
    }

    @GetMapping("/stats")
    public ResultWrapper<Stats> stats(@RequestParam("id") String id, @RequestParam("filter") String filter,
                                      @RequestParam("page") int page) {
        return getSuccessResultWrapper(notices.stats(id, filter, page));
    }
}
