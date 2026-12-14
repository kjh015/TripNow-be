package com.traveler.useractivity.domain.process.filter.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.traveler.useractivity.domain.process.filter.model.ActiveFilterRule;
import com.traveler.useractivity.global.exception.UserActivityServiceException;
import com.traveler.useractivity.global.exception.code.UserActivityServiceErrorCode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.expression.EvaluationException;
import org.springframework.expression.ParseException;

/** 평가는 실제 {@code SpelExpressionEvaluator}로 한다. 표현식 자체의 평가 규칙은 {@code SpelExpressionEvaluatorTest}가 맡는다. */
class FilterServiceTest {

    private static final Map<String, String> LOG = Map.of("stayTime", "30", "keyword", "제주도");

    private static final ActiveFilterRule PASSING = rule(1L, "#stayTime >= 0");
    private static final ActiveFilterRule FIRST_FAILING = rule(2L, "#stayTime > 100");
    private static final ActiveFilterRule SECOND_FAILING = rule(3L, "#keyword == '부산'");
    private static final ActiveFilterRule SYNTAX_ERROR = rule(4L, "#stayTime >");
    // 문자열과 숫자는 크기를 비교할 수 없다
    private static final ActiveFilterRule DATA_MISMATCH = rule(5L, "#keyword > 10");

    private final FilterService filterService = new FilterService();

    @ParameterizedTest(name = "활성 규칙이 {0}이면 통과한다")
    @NullAndEmptySource
    @DisplayName("활성 규칙이 null이거나 비어 있으면 통과로 보고 빈 결과를 반환한다")
    void returnsEmptyWhenNoActiveRules(List<ActiveFilterRule> rules) {
        // when
        Optional<ActiveFilterRule> result = filterService.findFirstFailedRule(LOG, rules);

        // then
        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("모든 규칙을 통과하면 빈 결과를 반환한다")
    void returnsEmptyWhenAllRulesPass() {
        // when
        Optional<ActiveFilterRule> result = filterService.findFirstFailedRule(LOG, List.of(PASSING));

        // then
        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("통과하지 못한 규칙이 여러 개면 순서상 첫 번째 실패 규칙을 반환한다")
    void returnsFirstFailedRule() {
        // when
        Optional<ActiveFilterRule> result =
                filterService.findFirstFailedRule(LOG, List.of(PASSING, FIRST_FAILING, SECOND_FAILING));

        // then
        assertThat(result).contains(FIRST_FAILING);
    }

    @Test
    @DisplayName("첫 실패 규칙에서 평가를 멈춰 그 뒤의 문법 오류 규칙은 평가하지 않는다")
    void stopsAtFirstFailedRule() {
        // when
        Optional<ActiveFilterRule> result =
                filterService.findFirstFailedRule(LOG, List.of(FIRST_FAILING, SYNTAX_ERROR));

        // then
        assertThat(result).contains(FIRST_FAILING);
    }

    @Test
    @DisplayName("SpEL 문법이 틀린 규칙이면 INVALID_FILTER_RULE_SYNTAX로 실패한다")
    void failsWithInvalidSyntaxWhenExpressionCannotBeParsed() {
        // when & then
        assertThatThrownBy(() -> filterService.findFirstFailedRule(LOG, List.of(PASSING, SYNTAX_ERROR)))
                .isInstanceOfSatisfying(UserActivityServiceException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(UserActivityServiceErrorCode.INVALID_FILTER_RULE_SYNTAX);
                    assertThat(e.getCause()).isInstanceOf(ParseException.class);
                });
    }

    @Test
    @DisplayName("로그 값의 타입이 규칙과 맞지 않아 평가할 수 없으면 LOG_DATA_MISMATCH로 실패한다")
    void failsWithLogDataMismatchWhenEvaluationFails() {
        // when & then
        assertThatThrownBy(() -> filterService.findFirstFailedRule(LOG, List.of(DATA_MISMATCH)))
                .isInstanceOfSatisfying(UserActivityServiceException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(UserActivityServiceErrorCode.LOG_DATA_MISMATCH);
                    assertThat(e.getCause()).isInstanceOf(EvaluationException.class);
                });
    }

    private static ActiveFilterRule rule(Long id, String expression) {
        return new ActiveFilterRule(id, "rule-" + id, expression);
    }
}
