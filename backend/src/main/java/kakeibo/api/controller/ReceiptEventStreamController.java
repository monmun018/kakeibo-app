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
   * Subscribes to real-time receipt events with automatic replay from Last-Event-ID.
   *
   * @param principal authenticated user
   * @param lastEventIdHeader optional Last-Event-ID header from SSE client reconnects
   * @return SSE emitter stream with keepalive comments and gap backfill
   */
  @GetMapping(value = "/receipts/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter streamReceiptEvents(
      @AuthenticationPrincipal UserPrincipal principal,
      @RequestHeader(name = "Last-Event-ID", required = false) String lastEventIdHeader) {
    Long lastEventId = null;
    if (lastEventIdHeader != null && !lastEventIdHeader.isBlank()) {
      try {
        lastEventId = Long.parseLong(lastEventIdHeader.trim());
      } catch (NumberFormatException ignored) {
      }
    }
    return streamService.createSubscription(principal.id().toString(), lastEventId);
  }
}
