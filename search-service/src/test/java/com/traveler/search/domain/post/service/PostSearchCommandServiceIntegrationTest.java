package com.traveler.search.domain.post.service;

import static com.traveler.search.testsupport.fixture.SearchFixture.READABLE_TIMESTAMP;
import static com.traveler.search.testsupport.fixture.SearchFixture.nextId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import com.traveler.search.domain.post.document.PostDocument;
import com.traveler.search.domain.post.dto.message.PostSearchMessage;
import com.traveler.search.domain.post.repository.PostDocumentRepository;
import com.traveler.search.global.exception.SearchServiceException;
import com.traveler.search.global.util.HangulUtils;
import com.traveler.search.testsupport.IntegrationTestSupport;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;

/** 버전 없는 메시지(버전 도입 전 발행분)의 기존 경로와 통계 갱신. 버전 있는 메시지는 PostVersionedIndexingIntegrationTest */
class PostSearchCommandServiceIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private PostSearchCommandService commandService;

    @Autowired
    private PostDocumentRepository postDocumentRepository;

    @Autowired
    private PostSearchQueryService queryService;

    @Test
    @DisplayName("(버전 없는 메시지) 생성 메시지로 문서를 만들고 초성 필드와 통계 기본값을 채운다")
    void createDocument() {
        // given
        long postId = nextId();

        // when
        commandService.createDocument(created(postId, "경주 황리단길"));

        // then
        PostDocument doc = postDocumentRepository.findById(postId).orElseThrow();
        assertThat(doc.getTitle()).isEqualTo("경주 황리단길");
        assertThat(doc.getTitleChosung()).isEqualTo(HangulUtils.extractChosung("경주 황리단길"));
        assertThat(doc.getCategory()).isEqualTo("FOOD");
        assertThat(doc.getLikeCount()).isZero();
        assertThat(doc.getImages()).hasSize(1);
    }

    @Test
    @DisplayName("(버전 없는 메시지) 같은 생성 메시지를 두 번 받아도 문서는 하나이고 내용이 같다")
    void createDocumentTwice() {
        // given
        long postId = nextId();
        long memberId = nextId();
        PostSearchMessage.CreatedDTO message = created(postId, memberId, "중복 수신");

        // when
        commandService.createDocument(message);
        commandService.createDocument(message);

        // then
        assertThat(postDocumentRepository.findAllByIdIn(List.of(postId))).hasSize(1);
        assertThat(postDocumentRepository.findById(postId).orElseThrow().getTitle())
                .isEqualTo("중복 수신");
    }

    @Test
    @DisplayName("(버전 없는 메시지) 부분 갱신은 메시지에 담긴 필드만 바꾸고 나머지는 유지한다")
    void updateDocumentPartially() {
        // given
        long postId = nextId();
        commandService.createDocument(created(postId, "원래 제목"));

        // when
        commandService.updateDocument(new PostSearchMessage.UpdatedDTO(
                postId, null, "바뀐 제목", null, null, null, null, null, null, READABLE_TIMESTAMP, null, null));

        // then
        PostDocument doc = postDocumentRepository.findById(postId).orElseThrow();
        assertThat(doc.getTitle()).isEqualTo("바뀐 제목");
        assertThat(doc.getContent()).isEqualTo("본문");
        assertThat(doc.getRegion()).isEqualTo("GYEONGGI");
    }

    @Test
    @DisplayName("통계 갱신은 카운트와 인기 점수를 함께 저장하고, 같은 메시지를 다시 받아도 값이 같다")
    void updateStatisticsIsIdempotent() {
        // given
        long postId = nextId();
        commandService.createDocument(created(postId, "통계"));
        PostSearchMessage.StatUpdatedDTO stat = new PostSearchMessage.StatUpdatedDTO(postId, 4.0, 2L, 3L, 10L, 1_000L);

        // when
        commandService.updateStatistics(stat);
        commandService.updateStatistics(stat);

        // then
        PostDocument doc = postDocumentRepository.findById(postId).orElseThrow();
        assertThat(doc.getLikeCount()).isEqualTo(3L);
        assertThat(doc.getCommentCount()).isEqualTo(2L);
        // 3*5 + 2*3 + 10*0.1 + 4.0*10
        assertThat(doc.getPopularityScoreValue()).isEqualTo(62.0);
    }

    @Test
    @DisplayName("syncedAt이 저장된 값보다 오래된 통계(재전송·순서 뒤바뀜)는 무시하고, 새로운 통계만 반영한다")
    void staleStatisticsAreIgnored() {
        long postId = nextId();
        commandService.createDocument(created(postId, "통계 순서"));

        commandService.updateStatistics(new PostSearchMessage.StatUpdatedDTO(postId, 4.0, 2L, 30L, 10L, 2_000L));
        commandService.updateStatistics(new PostSearchMessage.StatUpdatedDTO(postId, 1.0, 1L, 5L, 1L, 1_000L));

        PostDocument afterStale = postDocumentRepository.findById(postId).orElseThrow();
        assertThat(afterStale.getLikeCount()).isEqualTo(30L);
        assertThat(afterStale.getCommentCount()).isEqualTo(2L);

        commandService.updateStatistics(new PostSearchMessage.StatUpdatedDTO(postId, 3.0, 3L, 31L, 11L, 3_000L));

        PostDocument afterNewer = postDocumentRepository.findById(postId).orElseThrow();
        assertThat(afterNewer.getLikeCount()).isEqualTo(31L);
        assertThat(afterNewer.getCommentCount()).isEqualTo(3L);
        assertThat(afterNewer.getStarAvg()).isEqualTo(3.0);
    }

    @Test
    @DisplayName("(버전 없는 메시지) 같은 삭제 메시지를 두 번 받아도 예외 없이 문서가 없는 상태로 끝난다")
    void deleteDocumentTwice() {
        // given
        long postId = nextId();
        commandService.createDocument(created(postId, "삭제"));

        // when
        commandService.deleteDocument(new PostSearchMessage.DeletedDTO(postId, null, null));
        commandService.deleteDocument(new PostSearchMessage.DeletedDTO(postId, null, null));

        // then
        assertThat(postDocumentRepository.findById(postId)).isEmpty();
    }

    @Test
    @DisplayName("(버전 없는 메시지) 삭제 후 도착한 갱신 이벤트는 404로 실패하고, 통계 이벤트는 보이지 않는 자리 표시 문서만 만든다")
    void updateAfterDeleteFails() {
        long postId = nextId();
        commandService.createDocument(created(postId, "삭제 후 갱신"));
        commandService.deleteDocument(new PostSearchMessage.DeletedDTO(postId, null, null));

        assertDocumentMissing(() -> commandService.updateDocument(new PostSearchMessage.UpdatedDTO(
                postId, null, "늦게 온 갱신", null, null, null, null, null, null, null, null, null)));
        assertThat(postDocumentRepository.findById(postId)).isEmpty();

        commandService.updateStatistics(new PostSearchMessage.StatUpdatedDTO(postId, 1.0, 1L, 1L, 1L, 1_000L));

        PostDocument placeholder = postDocumentRepository.findById(postId).orElseThrow();
        assertThat(placeholder.isTombstone()).isTrue();
        assertThat(placeholder.getPostVersion()).isEqualTo(-1L);
        assertThat(placeholder.getTitle()).isNull();
        assertThatThrownBy(() -> queryService.getPostDetail(postId)).isInstanceOf(SearchServiceException.class);
    }

    private static void assertDocumentMissing(ThrowingCallable call) {
        assertThatThrownBy(call).satisfies(ex -> {
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(ex);
            assertThat(cause).isInstanceOf(ElasticsearchException.class);
            assertThat(((ElasticsearchException) cause).status()).isEqualTo(404);
        });
    }

    private static PostSearchMessage.CreatedDTO created(long postId, String title) {
        return created(postId, 1L, title);
    }

    private static PostSearchMessage.CreatedDTO created(long postId, long memberId, String title) {
        return new PostSearchMessage.CreatedDTO(
                postId,
                memberId,
                title,
                "본문",
                "FOOD",
                "GYEONGGI",
                "황리단길",
                "경상북도 경주시",
                READABLE_TIMESTAMP,
                List.of(new PostSearchMessage.ImageInfo("posts/" + memberId + "/a.png", 0)),
                null);
    }
}
