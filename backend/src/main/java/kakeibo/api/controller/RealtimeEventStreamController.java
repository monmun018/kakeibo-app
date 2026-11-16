package kakeibo.api.controller;

import kakeibo.platform.realtime.RealtimeStreamHub;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Unified authenticated Server-Sent Events (SSE) controller providing a single per-tab realtime
 * stream across all registered feature adapters.
 */
@RestController
public class RealtimeEventStreamController {

    private final RealtimeStreamHub streamHub;

    /**
     * Constructs the realtime stream controller backed by the shared SSE transport hub.
     *
     * @param streamHub shared per-user SSE transport hub
     */
    public RealtimeEventStreamController(RealtimeStreamHub streamHub) {
        this.streamHub = streamHub;
    }

    /**
     * Opens or resumes the authenticated user's shared realtime SSE stream at {@code GET /events}.
     *
     * @param principal authenticated user principal
     * @param lastEventIdHeader optional standard SSE {@code Last-Event-ID} header
     * @param lastEventIdParam optional {@code lastEventId} query parameter fallback
     * @return active {@link SseEmitter} streaming thin signals and adapter replay frames
     */
    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamEvents(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventIdHeader,
            @RequestParam(value = "lastEventId", required = false) String lastEventIdParam) {
        String effectiveCursor =
                normalizeCursor(lastEventIdHeader != null ? lastEventIdHeader : lastEventIdParam);
        if (principal.familyId() == null) {
            return streamHub.createSubscription(principal.id().toString(), effectiveCursor);
        }
        return streamHub.createSubscription(
                principal.id().toString(), principal.familyId(), effectiveCursor);
    }

    private String normalizeCursor(String rawCursor) {
        if (rawCursor == null || rawCursor.isBlank()) {
            return null;
        }
        return rawCursor.trim();
    }
}
