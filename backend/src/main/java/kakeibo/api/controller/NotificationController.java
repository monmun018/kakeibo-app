package kakeibo.api.controller;

import java.util.Locale;
import java.util.UUID;
import kakeibo.api.contract.common.PageDtos.PageResponse;
import kakeibo.api.contract.notifications.NotificationDtos.NotificationResponse;
import kakeibo.api.contract.notifications.NotificationDtos.UnreadCountResponse;
import kakeibo.contexts.notifications.application.NotificationCommandService;
import kakeibo.contexts.notifications.application.NotificationFilter;
import kakeibo.contexts.notifications.application.NotificationPage;
import kakeibo.contexts.notifications.application.NotificationQueryService;
import kakeibo.contexts.notifications.application.NotificationQueryService.ListNotificationsQuery;
import kakeibo.contexts.notifications.application.NotificationQueryService.UnreadCount;
import kakeibo.contexts.notifications.application.NotificationView;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes authenticated HTTP endpoints for querying, reading, and dismissing user notifications.
 * Derives user identity strictly from the authenticated principal.
 */
@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationCommandService commandService;
    private final NotificationQueryService queryService;

    /**
     * Constructs the controller with command and query application services.
     *
     * @param commandService mutation service for marking read and dismissing notifications
     * @param queryService query service for listing and counting notifications
     */
    public NotificationController(
            NotificationCommandService commandService, NotificationQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * Lists visible (non-dismissed) notifications for the authenticated user.
     *
     * @param principal authenticated user principal
     * @param filter optional filter mode (ALL, UNREAD, ALERTS), defaults to ALL
     * @param page zero-based page index, defaults to 0
     * @param size page size, defaults to 20
     * @return paged list of notification responses
     */
    @GetMapping
    public ResponseEntity<PageResponse<NotificationResponse>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "filter", defaultValue = "ALL") String filter,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        NotificationFilter parsedFilter = parseFilter(filter);
        NotificationPage result =
                queryService.list(new ListNotificationsQuery(principal.id(), parsedFilter, page, size));
        return ResponseEntity.ok(
                new PageResponse<>(
                        result.items().stream().map(this::toResponse).toList(),
                        result.page(),
                        result.size(),
                        result.total()));
    }

    /**
     * Returns the count of unread, non-dismissed notifications for the authenticated user.
     *
     * @param principal authenticated user principal
     * @return count response payload
     */
    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountResponse> getUnreadCount(
            @AuthenticationPrincipal UserPrincipal principal) {
        UnreadCount unread = queryService.countUnread(principal.id());
        return ResponseEntity.ok(new UnreadCountResponse(unread.count()));
    }

    /**
     * Marks a single visible notification as read for the authenticated user.
     *
     * @param principal authenticated user principal
     * @param id notification unique identifier
     * @return 204 No Content response
     */
    @PatchMapping("/{id}/read")
    @MutationAction("notifications.read")
    public ResponseEntity<Void> markRead(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        commandService.markRead(principal.id(), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Marks all unread, visible notifications as read for the authenticated user.
     *
     * @param principal authenticated user principal
     * @return 204 No Content response
     */
    @PostMapping("/read-all")
    @MutationAction("notifications.read-all")
    public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal UserPrincipal principal) {
        commandService.markAllRead(principal.id());
        return ResponseEntity.noContent().build();
    }

    /**
     * Soft-dismisses a single visible notification for the authenticated user.
     *
     * @param principal authenticated user principal
     * @param id notification unique identifier
     * @return 204 No Content response
     */
    @PostMapping("/{id}/dismiss")
    @MutationAction("notifications.dismiss")
    public ResponseEntity<Void> dismiss(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        commandService.dismiss(principal.id(), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Soft-dismisses all visible notifications for the authenticated user.
     *
     * @param principal authenticated user principal
     * @return 204 No Content response
     */
    @PostMapping("/dismiss-all")
    @MutationAction("notifications.dismiss-all")
    public ResponseEntity<Void> dismissAll(@AuthenticationPrincipal UserPrincipal principal) {
        commandService.dismissAll(principal.id());
        return ResponseEntity.noContent().build();
    }

    private NotificationResponse toResponse(NotificationView view) {
        return new NotificationResponse(
                view.id(),
                view.type(),
                view.category(),
                view.priority(),
                view.contentParams(),
                view.actionType(),
                view.actionParams(),
                view.createdAt(),
                view.read());
    }

    private NotificationFilter parseFilter(String raw) {
        if (raw == null || raw.isBlank()) {
            return NotificationFilter.ALL;
        }
        try {
            return NotificationFilter.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid notification filter: " + raw, ex);
        }
    }
}
