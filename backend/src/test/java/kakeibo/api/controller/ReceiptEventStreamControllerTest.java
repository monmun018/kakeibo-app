package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptEventStreamService;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Unit tests verifying header and query param parsing in {@link ReceiptEventStreamController}. */
class ReceiptEventStreamControllerTest {

    private ReceiptEventStreamService streamService;
    private ReceiptEventStreamController controller;

    private final UUID userId = UUID.randomUUID();
    private final UserPrincipal principal = new UserPrincipal(userId, "user@example.com", "USER");

    @BeforeEach
    void setUp() {
        streamService = mock(ReceiptEventStreamService.class);
        controller = new ReceiptEventStreamController(streamService);
    }

    @Test
    void streamReceiptEventsUsesLastEventIdHeaderWhenProvided() {
        SseEmitter emitter = new SseEmitter();
        when(streamService.createSubscription(userId.toString(), 42L)).thenReturn(emitter);

        SseEmitter result = controller.streamReceiptEvents(principal, "42", null);

        assertThat(result).isSameAs(emitter);
        verify(streamService).createSubscription(userId.toString(), 42L);
    }

    @Test
    void streamReceiptEventsFallsBackToQueryParamWhenHeaderMissing() {
        SseEmitter emitter = new SseEmitter();
        when(streamService.createSubscription(userId.toString(), 99L)).thenReturn(emitter);

        SseEmitter result = controller.streamReceiptEvents(principal, null, "99");

        assertThat(result).isSameAs(emitter);
        verify(streamService).createSubscription(userId.toString(), 99L);
    }

    @Test
    void streamReceiptEventsHandlesMalformedOrNullCursorGracefully() {
        SseEmitter emitter = new SseEmitter();
        when(streamService.createSubscription(userId.toString(), null)).thenReturn(emitter);

        SseEmitter result = controller.streamReceiptEvents(principal, "not-a-number", null);

        assertThat(result).isSameAs(emitter);
        verify(streamService).createSubscription(userId.toString(), null);
    }
}
