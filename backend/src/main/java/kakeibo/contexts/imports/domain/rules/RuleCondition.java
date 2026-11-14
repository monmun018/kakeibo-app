package kakeibo.contexts.imports.domain.rules;

import java.util.List;

/** Sealed condition DSL tree representing rule matching criteria. */
public sealed interface RuleCondition permits RuleCondition.Leaf, RuleCondition.Composite {

    enum CompositeType {
        ALL,
        ANY,
        NOT
    }

    record Leaf(String field, String operator, String value, List<String> values)
            implements RuleCondition {}

    record Composite(CompositeType type, List<RuleCondition> conditions, RuleCondition condition)
            implements RuleCondition {}
}
