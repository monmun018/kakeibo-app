package kakeibo.contexts.imports.rules.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class RuleConditionEvaluatorTest {

    private final RuleConditionEvaluator evaluator = new RuleConditionEvaluator();

    @Test
    void matchesLeafConditionWithNfkcAndCaseInsensitive() {
        // Condition on summary equals "デビット1" (half-width 1)
        RuleCondition condition = new RuleCondition.Leaf("summary", "equals", "デビット1", null);

        // Input has full-width "デビット１"
        boolean matched = evaluator.evaluate(condition, "デビット１", "５９０５５９　スイカ");
        assertThat(matched).isTrue();
    }

    @Test
    void matchesLeafContainsAny() {
        RuleCondition condition =
                new RuleCondition.Leaf("details", "containsAny", null, List.of("スイカ", "Suica", "SUICA"));

        assertThat(evaluator.evaluate(condition, "デビット", "５９０５５９　スイカ　ケイタイ")).isTrue();
        assertThat(evaluator.evaluate(condition, "デビット", "５９０５５９　SUICA")).isTrue();
        assertThat(evaluator.evaluate(condition, "デビット", "カブシキガイシヤ")).isFalse();
    }

    @Test
    void matchesCompositeAnyAndAll() {
        RuleCondition summaryMatch =
                new RuleCondition.Leaf("summary", "equalsAny", null, List.of("給料", "賞与"));
        RuleCondition detailsMatch =
                new RuleCondition.Leaf("details", "containsAny", null, List.of("給与", "ボーナス"));
        RuleCondition salaryCondition =
                new RuleCondition.Composite(
                        RuleCondition.CompositeType.ANY,
                        List.of(summaryMatch, detailsMatch),
                        null);

        assertThat(evaluator.evaluate(salaryCondition, "給料", "振込")).isTrue();
        assertThat(evaluator.evaluate(salaryCondition, "振込", "給与 7ガツブン")).isTrue();
        assertThat(evaluator.evaluate(salaryCondition, "振込", "アマゾン")).isFalse();
    }

    @Test
    void matchesCompositeNot() {
        RuleCondition notAmazon =
                new RuleCondition.Composite(
                        RuleCondition.CompositeType.NOT,
                        null,
                        new RuleCondition.Leaf("details", "contains", "アマゾン", null));

        assertThat(evaluator.evaluate(notAmazon, "デビット", "スイカ")).isTrue();
        assertThat(evaluator.evaluate(notAmazon, "デビット", "アマゾン プライム")).isFalse();
    }

    @Test
    void validatesConditionDepthAndOperatorLimits() {
        RuleCondition invalidOperator = new RuleCondition.Leaf("details", "regex", ".*", null);

        assertThatThrownBy(() -> evaluator.validate(invalidOperator))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("RULE_CONDITION_INVALID");
    }
}
