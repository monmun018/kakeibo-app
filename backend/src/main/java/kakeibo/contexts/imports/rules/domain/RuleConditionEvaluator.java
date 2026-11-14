package kakeibo.contexts.imports.rules.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/** Evaluates and validates rule conditions against normalized statement fields. */
public class RuleConditionEvaluator {

    private static final Set<String> ALLOWED_FIELDS = Set.of("summary", "details");
    private static final Set<String> ALLOWED_OPERATORS =
            Set.of("equals", "equalsAny", "contains", "containsAny", "startsWith", "endsWith");
    private static final int MAX_DEPTH = 5;
    private static final int MAX_NODES = 25;
    private static final int MAX_VALUE_LENGTH = 200;
    private static final int MAX_VALUES_COUNT = 50;

    /** Validates rule condition tree boundaries, fields, and operators. */
    public void validate(RuleCondition condition) {
        int nodeCount = validateNode(condition, 1);
        if (nodeCount > MAX_NODES) {
            throw new IllegalArgumentException(
                    "RULE_CONDITION_INVALID: Condition tree exceeds maximum nodes of " + MAX_NODES);
        }
    }

    private int validateNode(RuleCondition condition, int depth) {
        if (condition == null) {
            throw new IllegalArgumentException("RULE_CONDITION_INVALID: Condition node cannot be null");
        }
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException(
                    "RULE_CONDITION_INVALID: Condition exceeds maximum depth of " + MAX_DEPTH);
        }
        if (condition instanceof RuleCondition.Leaf leaf) {
            if (leaf.field() == null || !ALLOWED_FIELDS.contains(leaf.field().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException(
                        "RULE_CONDITION_INVALID: Unsupported condition field: " + leaf.field());
            }
            if (leaf.operator() == null || !ALLOWED_OPERATORS.contains(leaf.operator())) {
                throw new IllegalArgumentException(
                        "RULE_CONDITION_INVALID: Unsupported operator: " + leaf.operator());
            }
            if (leaf.value() != null && leaf.value().length() > MAX_VALUE_LENGTH) {
                throw new IllegalArgumentException(
                        "RULE_CONDITION_INVALID: Value exceeds maximum length of " + MAX_VALUE_LENGTH);
            }
            if (leaf.values() != null) {
                if (leaf.values().size() > MAX_VALUES_COUNT) {
                    throw new IllegalArgumentException(
                            "RULE_CONDITION_INVALID: Values list exceeds maximum items of " + MAX_VALUES_COUNT);
                }
                for (String v : leaf.values()) {
                    if (v != null && v.length() > MAX_VALUE_LENGTH) {
                        throw new IllegalArgumentException(
                                "RULE_CONDITION_INVALID: Value item exceeds maximum length of " + MAX_VALUE_LENGTH);
                    }
                }
            }
            return 1;
        } else if (condition instanceof RuleCondition.Composite comp) {
            if (comp.type() == null) {
                throw new IllegalArgumentException("RULE_CONDITION_INVALID: Composite type cannot be null");
            }
            int count = 1;
            if (comp.type() == RuleCondition.CompositeType.NOT) {
                if (comp.condition() == null) {
                    throw new IllegalArgumentException(
                            "RULE_CONDITION_INVALID: NOT condition must have a non-null target");
                }
                count += validateNode(comp.condition(), depth + 1);
            } else {
                if (comp.conditions() == null || comp.conditions().isEmpty()) {
                    throw new IllegalArgumentException(
                            "RULE_CONDITION_INVALID: Composite conditions list cannot be empty");
                }
                for (RuleCondition child : comp.conditions()) {
                    count += validateNode(child, depth + 1);
                }
            }
            return count;
        }
        throw new IllegalArgumentException("RULE_CONDITION_INVALID: Unknown condition node type");
    }

    /**
     * Evaluates a rule condition against raw summary and details strings using normalized comparison.
     */
    public boolean evaluate(RuleCondition condition, String rawSummary, String rawDetails) {
        if (condition == null) {
            return false;
        }
        String normSummary = normalize(rawSummary);
        String normDetails = normalize(rawDetails);
        return evalNode(condition, normSummary, normDetails);
    }

    private boolean evalNode(RuleCondition condition, String summary, String details) {
        if (condition instanceof RuleCondition.Leaf leaf) {
            String target = "summary".equalsIgnoreCase(leaf.field()) ? summary : details;
            if (target == null) {
                return false;
            }
            return switch (leaf.operator()) {
                case "equals" -> {
                    String val = normalize(leaf.value());
                    yield val != null && target.equals(val);
                }
                case "equalsAny" -> {
                    if (leaf.values() == null) yield false;
                    yield leaf.values().stream()
                            .map(this::normalize)
                            .filter(v -> v != null)
                            .anyMatch(target::equals);
                }
                case "contains" -> {
                    String val = normalize(leaf.value());
                    yield val != null && target.contains(val);
                }
                case "containsAny" -> {
                    if (leaf.values() == null) yield false;
                    yield leaf.values().stream()
                            .map(this::normalize)
                            .filter(v -> v != null)
                            .anyMatch(target::contains);
                }
                case "startsWith" -> {
                    String val = normalize(leaf.value());
                    yield val != null && target.startsWith(val);
                }
                case "endsWith" -> {
                    String val = normalize(leaf.value());
                    yield val != null && target.endsWith(val);
                }
                default -> false;
            };
        } else if (condition instanceof RuleCondition.Composite comp) {
            return switch (comp.type()) {
                case ALL ->
                    comp.conditions() != null
                            && comp.conditions().stream().allMatch(c -> evalNode(c, summary, details));
                case ANY ->
                    comp.conditions() != null
                            && comp.conditions().stream().anyMatch(c -> evalNode(c, summary, details));
                case NOT -> comp.condition() != null && !evalNode(comp.condition(), summary, details);
            };
        }
        return false;
    }

    private String normalize(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String nfkc = Normalizer.normalize(s, Normalizer.Form.NFKC);
        String collapsed = nfkc.replaceAll("\\s+", " ").trim();
        return collapsed.isEmpty() ? null : collapsed.toUpperCase(Locale.ROOT);
    }
}
