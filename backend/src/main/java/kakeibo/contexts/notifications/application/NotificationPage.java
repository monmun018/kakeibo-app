package kakeibo.contexts.notifications.application;

import java.util.List;

/**
 * Paged slice of notification views including pagination metadata.
 *
 * @param items items in the current page
 * @param page zero-based page index
 * @param size requested page size
 * @param total total matching elements across all pages
 */
public record NotificationPage(List<NotificationView> items, int page, int size, long total) {

    /** Normalizes {@code null} items to an empty list and defensively copies non-null lists. */
    public NotificationPage {
        items = items != null ? List.copyOf(items) : List.of();
    }
}
