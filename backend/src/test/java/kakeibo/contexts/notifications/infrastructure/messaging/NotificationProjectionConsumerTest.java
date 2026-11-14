package kakeibo.contexts.notifications.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.notifications.application.NotificationProjection;
import kakeibo.contexts.notifications.application.NotificationProjectionService;
import kakeibo.contexts.notifications.application.ProjectionResult;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** Unit tests for {@link NotificationProjectionConsumer}. */
class NotificationProjectionConsumerTest {

    private static final UUID EVENT_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-111111111111");
    private static final UUID USER_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-222222222222");
    private static final UUID RECEIPT_ID = UUID.fromString("018d3b5c-4f11-7a2e-8c33-333333333333");
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 30, 10, 0, 0, 0, ZoneOffset.UTC);

    private NotificationEventMapper mapper;
    private NotificationProjectionService projectionService;
    private NotificationProjectionConsumer consumer;

    @BeforeEach
    void setUp() {
        mapper = mock(NotificationEventMapper.class);
        projectionService = mock(NotificationProjectionService.class);
        consumer = new NotificationProjectionConsumer(mapper, projectionService);
    }

    @Test
    void consumesValidEventAndProjectsSuccessfully() {
        String route = "receipt.review.ready.v1";
        String payload = "{\"receiptId\":\"" + RECEIPT_ID + "\"}";
        NotificationProjection projection = sampleProjection();

        when(mapper.map(route, payload)).thenReturn(projection);
        when(projectionService.project(projection)).thenReturn(ProjectionResult.CREATED);

        assertThatNoException().isThrownBy(() -> consumer.consume(route, payload));

        verify(mapper).map(route, payload);
        verify(projectionService).project(projection);
    }

    @Test
    void consumesDuplicateEventAndReturnsNormally() {
        String route = "receipt.review.ready.v1";
        String payload = "{\"receiptId\":\"" + RECEIPT_ID + "\"}";
        NotificationProjection projection = sampleProjection();

        when(mapper.map(route, payload)).thenReturn(projection);
        when(projectionService.project(projection)).thenReturn(ProjectionResult.ALREADY_PROJECTED);

        assertThatNoException().isThrownBy(() -> consumer.consume(route, payload));

        verify(mapper).map(route, payload);
        verify(projectionService).project(projection);
    }

    @Test
    void onMessageRabbitListenerDelegatesToConsume() {
        String route = "receipt.review.ready.v1";
        String payload = "{\"receiptId\":\"" + RECEIPT_ID + "\"}";
        NotificationProjection projection = sampleProjection();

        when(mapper.map(route, payload)).thenReturn(projection);
        when(projectionService.project(projection)).thenReturn(ProjectionResult.CREATED);

        assertThatNoException().isThrownBy(() -> consumer.onMessage(payload, route));

        verify(mapper).map(route, payload);
        verify(projectionService).project(projection);
    }

    @Test
    void propagatesPersistenceExceptionForRabbitDlq() {
        String route = "receipt.review.ready.v1";
        String payload = "{\"receiptId\":\"" + RECEIPT_ID + "\"}";
        NotificationProjection projection = sampleProjection();

        when(mapper.map(route, payload)).thenReturn(projection);
        when(projectionService.project(projection))
                .thenThrow(new DataIntegrityViolationException("Database connection failure"));

        assertThatThrownBy(() -> consumer.consume(route, payload))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("Database connection failure");

        verify(projectionService).project(projection);
    }

    @Test
    void rejectsMalformedPayloadAndPropagatesIllegalArgumentException() {
        String route = "receipt.review.ready.v1";
        String payload = "{malformed-payload";

        when(mapper.map(route, payload))
                .thenThrow(new IllegalArgumentException("Failed to parse event payload"));

        assertThatThrownBy(() -> consumer.consume(route, payload))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Failed to parse event payload");

        verify(projectionService, never()).project(any());
    }

    private NotificationProjection sampleProjection() {
        return new NotificationProjection(
                EVENT_ID,
                USER_ID,
                NotificationType.RECEIPT_READY_FOR_REVIEW,
                NotificationCategory.RECEIPT,
                NotificationPriority.MEDIUM,
                Map.of("receiptId", RECEIPT_ID.toString()),
                NotificationActionType.REVIEW_RECEIPT,
                Map.of("receiptId", RECEIPT_ID.toString()),
                "ocr-ready:" + RECEIPT_ID,
                NOW);
    }
}
