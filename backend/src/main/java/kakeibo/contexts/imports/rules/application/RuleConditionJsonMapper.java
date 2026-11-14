package kakeibo.contexts.imports.rules.application;

import java.util.ArrayList;
import java.util.List;
import kakeibo.contexts.imports.rules.domain.RuleCondition;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Maps between domain RuleCondition sealed trees and json string. */
public final class RuleConditionJsonMapper {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RuleConditionJsonMapper() {}

    public static String toJson(RuleCondition condition) {
        try {
            JsonNode node = toNode(condition);
            return MAPPER.writeValueAsString(node);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Could not serialize rule condition", e);
        }
    }

    public static RuleCondition fromJson(String json) {
        try {
            JsonNode node = MAPPER.readTree(json);
            return fromNode(node);
        } catch (Exception e) {
            throw new IllegalArgumentException("RULE_CONDITION_INVALID: Invalid JSON", e);
        }
    }

    public static JsonNode toNode(RuleCondition condition) {
        if (condition instanceof RuleCondition.Leaf leaf) {
            ObjectNode node = MAPPER.createObjectNode();
            node.put("field", leaf.field());
            node.put("operator", leaf.operator());
            if (leaf.value() != null) {
                node.put("value", leaf.value());
            }
            if (leaf.values() != null) {
                ArrayNode arr = node.putArray("values");
                leaf.values().forEach(arr::add);
            }
            return node;
        } else if (condition instanceof RuleCondition.Composite comp) {
            ObjectNode node = MAPPER.createObjectNode();
            if (comp.type() == RuleCondition.CompositeType.NOT) {
                node.set("not", toNode(comp.condition()));
            } else {
                String key = comp.type() == RuleCondition.CompositeType.ALL ? "all" : "any";
                ArrayNode arr = node.putArray(key);
                if (comp.conditions() != null) {
                    for (RuleCondition child : comp.conditions()) {
                        arr.add(toNode(child));
                    }
                }
            }
            return node;
        }
        throw new IllegalArgumentException("Unknown condition type");
    }

    public static RuleCondition fromNode(JsonNode node) {
        if (node == null || node.isNull()) {
            throw new IllegalArgumentException("Node cannot be null");
        }
        if (node.has("all")) {
            List<RuleCondition> children = new ArrayList<>();
            for (JsonNode child : node.get("all")) {
                children.add(fromNode(child));
            }
            return new RuleCondition.Composite(RuleCondition.CompositeType.ALL, children, null);
        }
        if (node.has("any")) {
            List<RuleCondition> children = new ArrayList<>();
            for (JsonNode child : node.get("any")) {
                children.add(fromNode(child));
            }
            return new RuleCondition.Composite(RuleCondition.CompositeType.ANY, children, null);
        }
        if (node.has("not")) {
            return new RuleCondition.Composite(
                    RuleCondition.CompositeType.NOT, null, fromNode(node.get("not")));
        }
        String field = node.has("field") ? node.get("field").asText() : null;
        String operator = node.has("operator") ? node.get("operator").asText() : null;
        String value =
                node.has("value") && !node.get("value").isNull() ? node.get("value").asText() : null;
        List<String> values = null;
        if (node.has("values") && node.get("values").isArray()) {
            values = new ArrayList<>();
            for (JsonNode v : node.get("values")) {
                values.add(v.asText());
            }
        }
        return new RuleCondition.Leaf(field, operator, value, values);
    }
}
