package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import kakeibo.platform.realtime.RealtimeStreamHub;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Unit tests verifying principal and cursor extraction in {@link RealtimeEventStreamController}. */
class RealtimeEventStreamControllerTest {

    private RealtimeStreamHub streamHub;
    private RealtimeEventStreamController controller;

    private final UUID userId = UUID.randomUUID();
    private final UserPrincipal principal = new UserPrincipal(userId, "user@example.com", "USER");

    @BeforeEach
    void setUp() {
        streamHub = mock(RealtimeStreamHub.class);
        controller = new RealtimeEventStreamController(streamHub);
    }

    @Test
    void streamEventsPrefersLastEventIdHeaderAndNormalizesBlankCursor() {
        SseEmitter emitter = new SseEmitter();
        when(streamHub.createSubscription(userId.toString(), "17")).thenReturn(emitter);

        SseEmitter result = controller.streamEvents(principal, " 17 ", "99");

        assertThat(result).isSameAs(emitter);
        verify(streamHub).createSubscription(userId.toString(), "17");
    }

    @Test
    void streamEventsFallsBackToQueryParamWhenHeaderAbsent() {
        SseEmitter emitter = new SseEmitter();
        when(streamHub.createSubscription(userId.toString(), "99")).thenReturn(emitter);

        SseEmitter result = controller.streamEvents(principal, null, "99");

        assertThat(result).isSameAs(emitter);
        verify(streamHub).createSubscription(userId.toString(), "99");
    }

    @Test
    void streamEventsPassesNullWhenNeitherHeaderNorParamPresent() {
        SseEmitter emitter = new SseEmitter();
        when(streamHub.createSubscription(userId.toString(), null)).thenReturn(emitter);

        SseEmitter result = controller.streamEvents(principal, "   ", null);

        assertThat(result).isSameAs(emitter);
        verify(streamHub).createSubscription(userId.toString(), null);
    }
}
