package org.opsli.api.web.system.inbox;

import java.util.List;
import java.util.Map;

/** Tenant and sender always come from the authenticated operator. */
public interface NotificationSender {
    record Audience(String type, List<String> ids) {}
    record Request(String title, String content, Audience audience, String templateId,
                   Integer templateVersion, Map<String, String> variables) {}
    record Delivery(String id, int recipients) {}

    Delivery send(Request request);
}
