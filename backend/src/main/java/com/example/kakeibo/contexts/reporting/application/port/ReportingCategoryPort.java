package com.example.kakeibo.contexts.reporting.application.port;

import java.util.List;
import java.util.UUID;

public interface ReportingCategoryPort {

    List<CategoryView> listByUser(UUID userId);

    record CategoryView(UUID id, String name, String type, String color) {
    }
}
