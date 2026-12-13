package com.traveler.useractivity.domain.process.dedup.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.traveler.useractivity.domain.process.dedup.model.ActiveDedupRule;
import com.traveler.useractivity.domain.process.dedup.model.DedupResult;
import com.traveler.useractivity.domain.process.dedup.repository.DedupHistoryRepository;
import com.traveler.useractivity.domain.rule.dedup.definition.DedupSpec;
import com.traveler.useractivity.domain.rule.dedup.enums.MatchType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DedupServiceTest {

    private static final Long RULE_ID = 1L;
    private static final Long SECOND_RULE_ID = 2L;
    private static final Long THIRD_RULE_ID = 3L;
    private static final long TTL_SECONDS = 60L;

    /** SHA-256("action:click|user_id:u1"). 필드 이름 순으로 정렬해 "필드:값"을 "|"로 이은 문자열의 해시다 */
    private static final String CLICK_U1_KEY = "cf9b49df21dfba2b779190aff8b10259cf5612f116d31be253441221543a6649";

    /** SHA-256("action:click|user_id:u2") */
    private static final String CLICK_U2_KEY = "f1625da64ed474334c91b68ebc8ec8c7a6de1ada61d1407d500726f6c7b90a87";

    private static final Map<String, String> CLICK_U1_LOG = Map.of("action", "click", "user_id", "u1");

    @Mock
    private DedupHistoryRepository dedupHistoryRepository;

    @InjectMocks
    private DedupService dedupService;

    @ParameterizedTest(name = "활성 규칙이 {0}이면 비어 있다")
    @NullAndEmptySource
    @DisplayName("활성 규칙이 null이거나 비어 있으면 중복 기록을 조회하지 않고 빈 결과를 반환한다")
    void returnsEmptyWhenNoActiveRules(List<ActiveDedupRule> rules) {
        // when
        Optional<DedupResult> result = dedupService.findFirstDuplicatedRule(CLICK_U1_LOG, rules);

        // then
        assertThat(result).isEmpty();
        verify(dedupHistoryRepository, never()).saveIfAbsent(anyLong(), anyString(), anyLong());
    }

    @Test
    @DisplayName("EXACT_MATCH 조건의 값이 로그 값과 다르면 검사 대상이 아니어서 중복 기록을 조회하지 않는다")
    void skipsSpecWhenExactValueDiffers() {
        // given
        ActiveDedupRule rule = rule(RULE_ID, spec(exact("action", "view"), anyValue("user_id")));

        // when
        Optional<DedupResult> result = dedupService.findFirstDuplicatedRule(CLICK_U1_LOG, List.of(rule));

        // then
        assertThat(result).isEmpty();
        verify(dedupHistoryRepository, never()).saveIfAbsent(anyLong(), anyString(), anyLong());
    }

    @Test
    @DisplayName("조건 필드가 로그에 없으면 ANY_VALUE 조건이어도 검사 대상이 아니다")
    void skipsSpecWhenLogValueMissing() {
        // given
        ActiveDedupRule rule = rule(RULE_ID, spec(anyValue("session_id")));

        // when
        Optional<DedupResult> result = dedupService.findFirstDuplicatedRule(CLICK_U1_LOG, List.of(rule));

        // then
        assertThat(result).isEmpty();
        verify(dedupHistoryRepository, never()).saveIfAbsent(anyLong(), anyString(), anyLong());
    }

    @Test
    @DisplayName("EXACT_MATCH 값이 같고 처음 저장되면 정렬한 필드로 만든 키와 만료 시간으로 기록하고 중복이 아니다")
    void savesKeyAndReturnsEmptyWhenFirstEntry() {
        // given
        // 조건 순서와 관계없이 필드 이름 순으로 키를 만든다
        ActiveDedupRule rule = rule(RULE_ID, spec(anyValue("user_id"), exact("action", "click")));
        given(dedupHistoryRepository.saveIfAbsent(RULE_ID, CLICK_U1_KEY, TTL_SECONDS))
                .willReturn(true);

        // when
        Optional<DedupResult> result = dedupService.findFirstDuplicatedRule(CLICK_U1_LOG, List.of(rule));

        // then
        assertThat(result).isEmpty();
        verify(dedupHistoryRepository).saveIfAbsent(RULE_ID, CLICK_U1_KEY, TTL_SECONDS);
    }

    @Test
    @DisplayName("ANY_VALUE 조건은 값과 관계없이 필드가 있으면 검사하고, 이미 기록돼 있으면 그 규칙과 스펙을 중복으로 반환한다")
    void returnsRuleAndSpecWhenAlreadySaved() {
        // given
        DedupSpec spec = spec(anyValue("action"), anyValue("user_id"));
        ActiveDedupRule rule = rule(RULE_ID, spec);
        given(dedupHistoryRepository.saveIfAbsent(RULE_ID, CLICK_U1_KEY, TTL_SECONDS))
                .willReturn(false);

        // when
        Optional<DedupResult> result = dedupService.findFirstDuplicatedRule(CLICK_U1_LOG, List.of(rule));

        // then
        assertThat(result).contains(new DedupResult(rule, spec));
    }

    @Test
    @DisplayName("여러 규칙 중 처음으로 중복된 규칙을 반환하고 그 뒤 규칙은 검사하지 않는다")
    void returnsFirstDuplicatedRuleAndStops() {
        // given
        DedupSpec spec = spec(exact("action", "click"), anyValue("user_id"));
        ActiveDedupRule notDuplicated = rule(RULE_ID, spec);
        ActiveDedupRule duplicated = rule(SECOND_RULE_ID, spec);
        ActiveDedupRule alsoDuplicated = rule(THIRD_RULE_ID, spec);
        given(dedupHistoryRepository.saveIfAbsent(RULE_ID, CLICK_U1_KEY, TTL_SECONDS))
                .willReturn(true);
        given(dedupHistoryRepository.saveIfAbsent(SECOND_RULE_ID, CLICK_U1_KEY, TTL_SECONDS))
                .willReturn(false);

        // when
        Optional<DedupResult> result =
                dedupService.findFirstDuplicatedRule(CLICK_U1_LOG, List.of(notDuplicated, duplicated, alsoDuplicated));

        // then
        assertThat(result).contains(new DedupResult(duplicated, spec));
        verify(dedupHistoryRepository, never()).saveIfAbsent(eq(THIRD_RULE_ID), anyString(), anyLong());
    }

    @Test
    @DisplayName("조건에 없는 로그 필드는 키에 들어가지 않아 같은 키가 되고, 조건 필드 값이 다르면 다른 키가 된다")
    void buildsKeyOnlyFromConditionFieldValues() {
        // given
        ActiveDedupRule rule = rule(RULE_ID, spec(exact("action", "click"), anyValue("user_id")));
        Map<String, String> withExtraField = Map.of("action", "click", "user_id", "u1", "page", "home");
        Map<String, String> otherUser = Map.of("action", "click", "user_id", "u2");
        given(dedupHistoryRepository.saveIfAbsent(eq(RULE_ID), anyString(), eq(TTL_SECONDS)))
                .willReturn(true);

        // when
        dedupService.findFirstDuplicatedRule(CLICK_U1_LOG, List.of(rule));
        dedupService.findFirstDuplicatedRule(withExtraField, List.of(rule));
        dedupService.findFirstDuplicatedRule(otherUser, List.of(rule));

        // then
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(dedupHistoryRepository, times(3)).saveIfAbsent(eq(RULE_ID), keys.capture(), eq(TTL_SECONDS));
        assertThat(keys.getAllValues()).containsExactly(CLICK_U1_KEY, CLICK_U1_KEY, CLICK_U2_KEY);
    }

    private static ActiveDedupRule rule(Long ruleId, DedupSpec... specs) {
        return new ActiveDedupRule(ruleId, "rule-" + ruleId, List.of(specs));
    }

    private static DedupSpec spec(DedupSpec.Condition... conditions) {
        return new DedupSpec(List.of(conditions), new DedupSpec.ExpirationTime(0, 0, 1, 0));
    }

    private static DedupSpec.Condition exact(String field, String value) {
        return new DedupSpec.Condition(field, value, MatchType.EXACT_MATCH);
    }

    private static DedupSpec.Condition anyValue(String field) {
        return new DedupSpec.Condition(field, null, MatchType.ANY_VALUE);
    }
}
