package com.example.kakeibo.contexts.identity.infrastructure.external;

import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import com.example.kakeibo.contexts.identity.application.port.DefaultCategoryProvisioningPort;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceDefaultCategoryProvisioningAdapter implements DefaultCategoryProvisioningPort {

    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;

    public PersistenceDefaultCategoryProvisioningAdapter(
            CategoryRepository categoryRepository,
            UserRepository userRepository) {
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
    }

    @Override
    public void provisionDefaults(UUID userId, String localeTag) {
        if (categoryRepository.existsByUserId(userId)) {
            return;
        }
        UserEntity user = userRepository.findById(userId).orElseThrow();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        for (DefaultCategory category : resolveDefaultCategories(localeTag)) {
            CategoryEntity entity = new CategoryEntity();
            entity.setUser(user);
            entity.setName(category.name());
            entity.setType(category.type());
            entity.setIcon(category.icon());
            entity.setColor(category.color());
            entity.setSortOrder(category.sortOrder());
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            categoryRepository.save(entity);
        }
    }

    private List<DefaultCategory> resolveDefaultCategories(String localeTag) {
        String locale = normalizeLocale(localeTag);
        if ("JP".equals(locale)) return DEFAULT_CATEGORIES_JP;
        if ("VN".equals(locale)) return DEFAULT_CATEGORIES_VN;
        return DEFAULT_CATEGORIES_EN;
    }

    private String normalizeLocale(String localeTag) {
        if (localeTag == null || localeTag.isBlank()) return "EN";
        String raw = localeTag.trim().toUpperCase(Locale.ROOT);
        if ("JA".equals(raw) || "JA-JP".equals(raw) || "JP".equals(raw)) return "JP";
        if ("VI".equals(raw) || "VI-VN".equals(raw) || "VN".equals(raw)) return "VN";
        if ("EN".equals(raw) || raw.startsWith("EN-")) return "EN";
        return "EN";
    }

    private record DefaultCategory(String name, String type, String icon, String color, int sortOrder) {}

    private static final List<DefaultCategory> DEFAULT_CATEGORIES_JP = List.of(
            new DefaultCategory("食費", "expense", "utensils", "#f97316", 1),
            new DefaultCategory("交通費", "expense", "train", "#0ea5e9", 2),
            new DefaultCategory("買い物", "expense", "shopping-bag", "#6366f1", 3),
            new DefaultCategory("光熱費", "expense", "bolt", "#eab308", 4),
            new DefaultCategory("住居", "expense", "home", "#22c55e", 5),
            new DefaultCategory("通信費", "expense", "smartphone", "#14b8a6", 6),
            new DefaultCategory("保険", "expense", "shield", "#64748b", 7),
            new DefaultCategory("税金", "expense", "landmark", "#dc2626", 8),
            new DefaultCategory("娯楽", "expense", "gamepad", "#a855f7", 9),
            new DefaultCategory("サブスク", "expense", "repeat", "#ec4899", 10),
            new DefaultCategory("その他", "expense", "dots", "#9ca3af", 99),
            new DefaultCategory("給与", "income", "wallet", "#16a34a", 1),
            new DefaultCategory("賞与", "income", "gift", "#22c55e", 2),
            new DefaultCategory("副業", "income", "briefcase", "#0ea5e9", 3),
            new DefaultCategory("投資収益", "income", "trending-up", "#84cc16", 4),
            new DefaultCategory("返金", "income", "rotate-ccw", "#14b8a6", 5),
            new DefaultCategory("その他収入", "income", "dots", "#9ca3af", 99));

    private static final List<DefaultCategory> DEFAULT_CATEGORIES_VN = List.of(
            new DefaultCategory("Ăn uống", "expense", "utensils", "#f97316", 1),
            new DefaultCategory("Đi lại", "expense", "motorbike", "#0ea5e9", 2),
            new DefaultCategory("Mua sắm", "expense", "shopping-bag", "#6366f1", 3),
            new DefaultCategory("Hóa đơn", "expense", "bolt", "#eab308", 4),
            new DefaultCategory("Nhà ở", "expense", "home", "#22c55e", 5),
            new DefaultCategory("Sức khỏe", "expense", "heart", "#ef4444", 6),
            new DefaultCategory("Giải trí", "expense", "gamepad", "#a855f7", 7),
            new DefaultCategory("Giáo dục", "expense", "book", "#14b8a6", 8),
            new DefaultCategory("Hiếu hỉ/Quà tặng", "expense", "gift", "#ec4899", 9),
            new DefaultCategory("Khác", "expense", "dots", "#9ca3af", 99),
            new DefaultCategory("Lương", "income", "wallet", "#16a34a", 1),
            new DefaultCategory("Thưởng", "income", "gift", "#22c55e", 2),
            new DefaultCategory("Làm thêm", "income", "briefcase", "#0ea5e9", 3),
            new DefaultCategory("Đầu tư", "income", "trending-up", "#84cc16", 4),
            new DefaultCategory("Khác", "income", "dots", "#9ca3af", 99));

    private static final List<DefaultCategory> DEFAULT_CATEGORIES_EN = List.of(
            new DefaultCategory("Food & Dining", "expense", "utensils", "#f97316", 1),
            new DefaultCategory("Transport", "expense", "car", "#0ea5e9", 2),
            new DefaultCategory("Shopping", "expense", "shopping-bag", "#6366f1", 3),
            new DefaultCategory("Bills & Utilities", "expense", "bolt", "#eab308", 4),
            new DefaultCategory("Housing", "expense", "home", "#22c55e", 5),
            new DefaultCategory("Health", "expense", "heart", "#ef4444", 6),
            new DefaultCategory("Entertainment", "expense", "gamepad", "#a855f7", 7),
            new DefaultCategory("Education", "expense", "book", "#14b8a6", 8),
            new DefaultCategory("Subscriptions", "expense", "repeat", "#ec4899", 9),
            new DefaultCategory("Other", "expense", "dots", "#9ca3af", 99),
            new DefaultCategory("Salary", "income", "wallet", "#16a34a", 1),
            new DefaultCategory("Bonus", "income", "gift", "#22c55e", 2),
            new DefaultCategory("Freelance", "income", "briefcase", "#0ea5e9", 3),
            new DefaultCategory("Investment", "income", "trending-up", "#84cc16", 4),
            new DefaultCategory("Refund", "income", "rotate-ccw", "#14b8a6", 5),
            new DefaultCategory("Other Income", "income", "dots", "#9ca3af", 99));
}
