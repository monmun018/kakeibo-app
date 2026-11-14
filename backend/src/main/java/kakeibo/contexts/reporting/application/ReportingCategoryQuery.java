package kakeibo.contexts.reporting.application;

import java.util.List;
import java.util.UUID;

/** Read-side contract for retrieving category details needed for reporting projections. */
public interface ReportingCategoryQuery {

    /**
     * Retrieves category projections for the given user.
     *
     * @param userId user identifier
     * @return category summary views
     */
    List<CategoryView> listByUser(UUID userId);

    /** Category summary view projection. */
    record CategoryView(UUID id, String name, String type, String color) {}
}
