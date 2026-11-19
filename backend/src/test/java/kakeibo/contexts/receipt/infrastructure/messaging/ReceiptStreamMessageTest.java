package kakeibo.contexts.receipt.infrastructure.messaging;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptEventRepository;
import kakeibo.contexts.receipt.application.ReceiptEventStreamService;
import kakeibo.contexts.receipt.application.ReceiptJsonCodec;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.contexts.receipt.domain.ReceiptEventRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.ObjectMapper;

class ReceiptStreamMessageTest {

    @Test
    void publisherAndConsumerPreserveOwnerSequenceTypeAndPayload() {
        var repository = mock(ReceiptEventRepository.class);
        var rabbit = mock(RabbitTemplate.class);
        var stream = mock(ReceiptEventStreamService.class);
        var codec = new ReceiptJsonCodec(new ObjectMapper());
        var owner = UUID.randomUUID();
        var receipt = UUID.randomUUID();
        String payload = "{\"state\":\"REVIEW_READY\"}";
        var event = new ReceiptEvent(UUID.randomUUID(), owner, 7L, receipt, 2L, "receipt.review-ready", payload);
        when(repository.findUnpublishedEvents()).thenReturn(List.of(event));

        new ReceiptEventOutboxPublisher(repository, rabbit, codec).publishPendingEvents();
        var message = ArgumentCaptor.forClass(String.class);
        verify(rabbit).convertAndSend(eq(ReceiptOcrRabbitConfig.RECEIPT_EVENTS_FANOUT), eq(""), message.capture());
        new ReceiptRabbitStreamConsumer(stream, codec).onReceiptEvent(message.getValue());

        verify(stream).deliverLiveEvent(
                owner.toString(), new ReceiptEventRecord(7L, "receipt.review-ready", receipt, 2L, payload));
        verify(repository).save(event);
    }

    @Test
    void ignoresMessageWithoutOwner() {
        var stream = mock(ReceiptEventStreamService.class);
        var consumer = new ReceiptRabbitStreamConsumer(stream, new ReceiptJsonCodec(new ObjectMapper()));
        consumer.onReceiptEvent("{\"type\":\"receipt.review-ready\",\"sequence\":7}");
        verifyNoInteractions(stream);
    }
}
