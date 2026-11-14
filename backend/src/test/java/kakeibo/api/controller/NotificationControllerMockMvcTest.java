package kakeibo.api.controller;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.notifications.application.NotificationCommandService;
import kakeibo.contexts.notifications.application.NotificationFilter;
import kakeibo.contexts.notifications.application.NotificationPage;
import kakeibo.contexts.notifications.application.NotificationQueryService;
import kakeibo.contexts.notifications.application.NotificationView;
import kakeibo.contexts.notifications.domain.NotificationActionType;
import kakeibo.contexts.notifications.domain.NotificationCategory;
import kakeibo.contexts.notifications.domain.NotificationPriority;
import kakeibo.contexts.notifications.domain.NotificationType;
import kakeibo.platform.security.UserPrincipal;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Verifies NotificationController routing, HTTP methods, status codes, and serialization. */
class NotificationControllerMockMvcTest {

    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");

    private NotificationCommandService commandService;
    private NotificationQueryService queryService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        commandService = mock(NotificationCommandService.class);
        queryService = mock(NotificationQueryService.class);
        mockMvc =
                MockMvcBuilders.standaloneSetup(new NotificationController(commandService, queryService))
                        .setControllerAdvice(new GlobalExceptionHandler())
                        .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                        .build();
        authenticate(USER_ID);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listNotificationsReturnsPagedViewsWithoutInternalFields() throws Exception {
        UUID notificationId = UUID.fromString("20000000-0000-0000-0000-000000000002");
        OffsetDateTime createdAt = OffsetDateTime.of(2026, 8, 30, 10, 0, 0, 0, ZoneOffset.UTC);
        NotificationView view =
                new NotificationView(
                        notificationId,
                        NotificationType.RECEIPT_READY_FOR_REVIEW,
                        NotificationCategory.RECEIPT,
                        NotificationPriority.HIGH,
                        Map.of("receiptId", "rec-123"),
                        NotificationActionType.REVIEW_RECEIPT,
                        Map.of("receiptId", "rec-123"),
                        createdAt,
                        null);
        when(queryService.list(
                        eq(
                                new NotificationQueryService.ListNotificationsQuery(
                                        USER_ID, NotificationFilter.ALL, 0, 20))))
                .thenReturn(new NotificationPage(List.of(view), 0, 20, 1));

        mockMvc
                .perform(
                        get("/notifications").param("page", "0").param("size", "20").param("filter", "ALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(notificationId.toString()))
                .andExpect(jsonPath("$.items[0].type").value("RECEIPT_READY_FOR_REVIEW"))
                .andExpect(jsonPath("$.items[0].category").value("RECEIPT"))
                .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[0].contentParams.receiptId").value("rec-123"))
                .andExpect(jsonPath("$.items[0].actionType").value("REVIEW_RECEIPT"))
                .andExpect(jsonPath("$.items[0].actionParams.receiptId").value("rec-123"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-08-30T10:00:00Z"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].userId").doesNotExist())
                .andExpect(jsonPath("$.items[0].sourceEventId").doesNotExist())
                .andExpect(jsonPath("$.items[0].deduplicationKey").doesNotExist())
                .andExpect(jsonPath("$.items[0].dismissedAt").doesNotExist());

        verify(queryService)
                .list(
                        new NotificationQueryService.ListNotificationsQuery(
                                USER_ID, NotificationFilter.ALL, 0, 20));
    }

    @Test
    void listNotificationsParsesCaseInsensitiveFilter() throws Exception {
        when(queryService.list(any())).thenReturn(new NotificationPage(List.of(), 0, 20, 0));

        mockMvc.perform(get("/notifications").param("filter", "alerts")).andExpect(status().isOk());

        verify(queryService)
                .list(
                        new NotificationQueryService.ListNotificationsQuery(
                                USER_ID, NotificationFilter.ALERTS, 0, 20));
    }

    @Test
    void getUnreadCountReturnsCount() throws Exception {
        when(queryService.countUnread(USER_ID)).thenReturn(new NotificationQueryService.UnreadCount(3));

        mockMvc
                .perform(get("/notifications/unread-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));

        verify(queryService).countUnread(USER_ID);
    }

    @Test
    void patchMarkReadReturnsNoContent() throws Exception {
        UUID notificationId = UUID.randomUUID();

        mockMvc
                .perform(patch("/notifications/{id}/read", notificationId))
                .andExpect(status().isNoContent());

        verify(commandService).markRead(USER_ID, notificationId);
    }

    @Test
    void patchMarkReadReturnsNotFoundWhenMissingOrForeign() throws Exception {
        UUID notificationId = UUID.randomUUID();
        Mockito.doThrow(new NotFoundException("Notification not found"))
                .when(commandService)
                .markRead(USER_ID, notificationId);

        mockMvc
                .perform(patch("/notifications/{id}/read", notificationId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").value("Notification not found"));
    }

    @Test
    void postReadAllReturnsNoContent() throws Exception {
        mockMvc.perform(post("/notifications/read-all")).andExpect(status().isNoContent());

        verify(commandService).markAllRead(USER_ID);
    }

    @Test
    void postDismissReturnsNoContent() throws Exception {
        UUID notificationId = UUID.randomUUID();

        mockMvc
                .perform(post("/notifications/{id}/dismiss", notificationId))
                .andExpect(status().isNoContent());

        verify(commandService).dismiss(USER_ID, notificationId);
    }

    @Test
    void postDismissReturnsNotFoundWhenMissingOrForeign() throws Exception {
        UUID notificationId = UUID.randomUUID();
        Mockito.doThrow(new NotFoundException("Notification not found"))
                .when(commandService)
                .dismiss(USER_ID, notificationId);

        mockMvc
                .perform(post("/notifications/{id}/dismiss", notificationId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").value("Notification not found"));
    }

    @Test
    void postDismissAllReturnsNoContent() throws Exception {
        mockMvc.perform(post("/notifications/dismiss-all")).andExpect(status().isNoContent());

        verify(commandService).dismissAll(USER_ID);
    }

    private void authenticate(UUID userId) {
        UserPrincipal principal = new UserPrincipal(userId, "user@example.test", "USER");
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null));
    }
}
