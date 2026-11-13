package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.http.HttpServletResponse;
import java.io.EOFException;
import java.io.IOException;
import java.util.stream.Stream;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Exercises receipt stream termination through MVC without waiting for the container timeout. */
class ReceiptStreamExceptionHandlerTest {

    private final StreamController controller = new StreamController();
    private final Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private MockMvc mockMvc;
    private Level previousLevel;

    @BeforeEach
    void setUp() {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        logs.start();
        logger.addAppender(logs);
        mockMvc =
                MockMvcBuilders.standaloneSetup(controller)
                        .setControllerAdvice(new GlobalExceptionHandler())
                        .build();
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(logs);
        logger.setLevel(previousLevel);
        logs.stop();
    }

    @Test
    void timeoutPreservesCommittedStreamWithoutErrorBodyOrStackTrace() throws Exception {
        MvcResult result = openStream(true);
        String originalBody = result.getResponse().getContentAsString();
        controller.emitter.completeWithError(new AsyncRequestTimeoutException());

        mockMvc
                .perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(originalBody));
        assertQuietTermination();
    }

    @Test
    void timeoutBeforeFirstEventKeepsEventStreamResponseForReconnect() throws Exception {
        MvcResult result = openStream(false);
        controller.emitter.completeWithError(new AsyncRequestTimeoutException());

        mockMvc
                .perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string(""));
        assertQuietTermination();
    }

    @ParameterizedTest
    @MethodSource("disconnects")
    void clientDisconnectDoesNotAppendJsonOrLogServerError(Exception exception) throws Exception {
        MvcResult result = openStream(true);
        String originalBody = result.getResponse().getContentAsString();
        controller.emitter.completeWithError(exception);

        mockMvc
                .perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(originalBody));
        assertQuietTermination();
    }

    static Stream<Exception> disconnects() {
        return Stream.of(
                new ClientAbortException("client gone"),
                new IOException("Broken pipe"),
                new IOException("Connection reset by peer"),
                new AsyncRequestNotUsableException("response closed"),
                new IllegalStateException("async write failed", new IOException("Broken pipe")));
    }

    @Test
    void ordinaryStreamFailureStillReturnsAndLogsServerError() throws Exception {
        assertServerFailure(new IllegalStateException("event serialization failed"));
    }

    @Test
    void unrelatedIoFailureStillReturnsAndLogsServerError() throws Exception {
        assertServerFailure(new IOException("receipt storage unavailable"));
    }

    @Test
    void upstreamConnectionFailureIsNotMistakenForClientDisconnect() throws Exception {
        assertServerFailure(
                new ResourceAccessException("upstream failed", new IOException("Broken pipe")));
    }

    @Test
    void nonStreamingTimeoutRetainsServiceUnavailableStatus() throws Exception {
        mockMvc.perform(get("/slow-request")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void truncatedBackupIsNotMistakenForSseDisconnect() throws Exception {
        mockMvc
                .perform(get("/broken-backup"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
        assertThat(logs.list).anyMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    void normalStreamStillDeliversEvents() throws Exception {
        MvcResult result = openStream(true);
        controller.emitter.send(SseEmitter.event().id("2").name("receipt.ready").data("{}"));
        controller.emitter.complete();

        mockMvc
                .perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
        assertThat(result.getResponse().getContentAsString())
                .contains("event:stream.init", "id:2", "event:receipt.ready");
    }

    private MvcResult openStream(boolean sendInitialEvent) throws Exception {
        controller.sendInitialEvent = sendInitialEvent;
        return mockMvc.perform(get("/receipts/events")).andExpect(request().asyncStarted()).andReturn();
    }

    private void assertQuietTermination() {
        assertThat(logs.list).noneMatch(event -> event.getLevel().isGreaterOrEqual(Level.WARN));
        assertThat(logs.list).allMatch(event -> event.getThrowableProxy() == null);
    }

    private void assertServerFailure(Exception exception) throws Exception {
        MvcResult result = openStream(false);
        controller.emitter.completeWithError(exception);
        mockMvc
                .perform(asyncDispatch(result))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
        assertThat(logs.list)
                .anyMatch(event -> event.getLevel() == Level.ERROR && event.getThrowableProxy() != null);
    }

    /** Provides controllable async responses to exercise the real global advice. */
    @RestController
    static class StreamController {
        private SseEmitter emitter;
        private boolean sendInitialEvent;

        /** Starts an SSE response, optionally committing it before an async failure. */
        @GetMapping(value = "/receipts/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        public SseEmitter stream(HttpServletResponse response) throws IOException {
            emitter = new SseEmitter();
            if (sendInitialEvent) {
                emitter.send(SseEmitter.event().name("stream.init").data("{}"));
            }
            return emitter;
        }

        /** Represents a timed-out request that has no streaming response contract. */
        @GetMapping("/slow-request")
        public String slowRequest() {
            throw new AsyncRequestTimeoutException();
        }

        /** Models restore wrapping an archive read failure, unrelated to the response connection. */
        @GetMapping("/broken-backup")
        public String brokenBackup() {
            throw new IllegalStateException(
                    "Cannot read stored archive", new EOFException("truncated ZIP"));
        }
    }
}
