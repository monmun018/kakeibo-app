package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.ImportWindow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

class GmailInboxAdapterTest {

  private final Gmail gmail = mock(Gmail.class);
  private final Gmail.Users users = mock(Gmail.Users.class);
  private final Gmail.Users.Messages messages = mock(Gmail.Users.Messages.class);
  private GmailInboxAdapter adapter;

  @BeforeEach
  void setUp() throws Exception {
    when(gmail.users()).thenReturn(users);
    when(users.messages()).thenReturn(messages);
    adapter = new GmailInboxAdapter(gmail, new GmailMimeDecoder(), new SimpleMeterRegistry());
  }

  @Test
  void searchUsesDeliveredToAndEpochSeconds() throws Exception {
    OffsetDateTime after = OffsetDateTime.of(2026, 8, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    OffsetDateTime before = OffsetDateTime.of(2026, 8, 2, 0, 0, 0, 0, ZoneOffset.UTC);
    Gmail.Users.Messages.List list = mock(Gmail.Users.Messages.List.class);
    when(messages.list("me")).thenReturn(list);
    when(list.setQ("deliveredto:import@example.test after:1785542400 before:1785628800"))
        .thenReturn(list);
    when(list.setMaxResults(100L)).thenReturn(list);
    when(list.execute()).thenReturn(new ListMessagesResponse().setMessages(List.of()));

    adapter.search(
        new EmailSearchRequest(
            "import@example.test", new ImportWindow(after, before), "continuation-token"));

    verify(list).setQ("deliveredto:import@example.test after:1785542400 before:1785628800");
    verify(list).setMaxResults(100L);
    verify(list).setPageToken("continuation-token");
  }

  @Test
  void rawBatchNeverExceedsFiftyAndOversizedMetadataSkipsRaw() throws Exception {
    Gmail.Users.Messages.Get metadata = mock(Gmail.Users.Messages.Get.class);
    when(messages.get("me", "oversized")).thenReturn(metadata);
    when(metadata.setFormat("metadata")).thenReturn(metadata);
    when(metadata.setMetadataHeaders(List.of("Delivered-To", "Authentication-Results", "From")))
        .thenReturn(metadata);
    when(metadata.execute())
        .thenReturn(
            new Message()
                .setId("oversized")
                .setInternalDate(1_785_542_400_000L)
                .setSizeEstimate(1_048_577)
                .setPayload(new MessagePart()));

    adapter.getMetadataBatch(List.of("oversized"));
    List<String> ids =
        java.util.stream.IntStream.range(0, 51).mapToObj(index -> "id-" + index).toList();

    assertThat(adapter.getRawMessageBatch(ids)).isEmpty();
    verify(metadata).setFormat("metadata");
  }

  @Test
  void rawBatchMaterializesAtMostFiftyEligibleMessages() throws Exception {
    Gmail.Users.Messages.Get metadataGet = mock(Gmail.Users.Messages.Get.class);
    Gmail.Users.Messages.Get rawGet = mock(Gmail.Users.Messages.Get.class);
    AtomicInteger gets = new AtomicInteger();
    when(messages.get(ArgumentMatchers.eq("me"), ArgumentMatchers.anyString()))
        .thenAnswer(invocation -> gets.getAndIncrement() < 50 ? metadataGet : rawGet);
    when(metadataGet.setFormat("metadata")).thenReturn(metadataGet);
    when(metadataGet.setMetadataHeaders(ArgumentMatchers.anyList())).thenReturn(metadataGet);
    when(rawGet.setFormat("raw")).thenReturn(rawGet);
    Message metadata = new Message().setSizeEstimate(256).setInternalDate(1_785_542_400_000L);
    Message raw =
        new Message()
            .setRaw(
                Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString("Content-Type: text/plain\\r\\n\\r\\nsynthetic".getBytes()));
    when(metadataGet.execute()).thenReturn(metadata);
    when(rawGet.execute()).thenReturn(raw);
    List<String> ids =
        java.util.stream.IntStream.range(0, 51).mapToObj(index -> "id-" + index).toList();

    adapter.getMetadataBatch(ids);

    assertThat(adapter.getRawMessageBatch(ids)).hasSize(50);
    verify(messages, times(100)).get(ArgumentMatchers.eq("me"), ArgumentMatchers.anyString());
  }
}
