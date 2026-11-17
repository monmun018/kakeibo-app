package kakeibo.api.controller;

import kakeibo.contexts.receipt.application.ReceiptEventStreamService;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Exposes the authenticated real-time Server-Sent Events (SSE) stream for receipts. */
@RestController
@RequestMapping
public class ReceiptEventStreamController {

    private final ReceiptEventStreamService streamService;

    /** Initializes the stream controller with the event stream orchestrator service. */
    public ReceiptEventStreamController(ReceiptEventStreamService streamService) {
        this.streamService = streamService;
    }

    /**
     * Subscribes to real-time receipt events with automatic replay from Last-Event-ID header or
     * lastEventId query parameter.
     *
     * @param principal authenticated user
     * @param lastEventIdHeader optional Last-Event-ID header from SSE client reconnects
     * @param lastEventIdParam optional lastEventId query parameter for standard EventSource clients
     * @return SSE emitter stream with keepalive comments and gap backfill
     */
    @GetMapping(value = "/receipts/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamReceiptEvents(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(name = "Last-Event-ID", required = false) String lastEventIdHeader,
            @org.springframework.web.bind.annotation.RequestParam(name = "lastEventId", required = false)
                    String lastEventIdParam) {
        String rawId =
                (lastEventIdHeader != null && !lastEventIdHeader.isBlank())
                        ? lastEventIdHeader
                        : lastEventIdParam;
        Long lastEventId = null;
        if (rawId != null && !rawId.isBlank()) {
            try {
                lastEventId = Long.parseLong(rawId.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        if (principal.familyId() == null) {
            return streamService.createSubscription(principal.id().toString(), lastEventId);
        }
        return streamService.createSubscription(
                principal.id().toString(), principal.familyId(), lastEventId);
    }
}
