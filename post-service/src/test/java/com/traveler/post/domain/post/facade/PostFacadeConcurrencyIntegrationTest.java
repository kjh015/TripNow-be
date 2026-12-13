package com.traveler.post.domain.post.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.post.domain.post.dto.request.PostRequest;
import com.traveler.post.domain.post.service.PostService;
import com.traveler.post.global.exception.PostServiceException;
import com.traveler.post.global.exception.code.PostServiceErrorCode;
import com.traveler.post.testsupport.IntegrationTestSupport;
import com.traveler.post.testsupport.fixture.PostFixture;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 같은 게시글의 수정과 삭제가 동시에 들어와도 게시글 행 락(FOR UPDATE)으로 직렬화되어, 둘 중 한 순서의 결과만 나오는지 확인한다.
 *
 * <p>수정 뒤 삭제면 둘 다 성공하고, 삭제 뒤 수정이면 수정은 삭제된 글을 찾지 못해 POST_NOT_FOUND로 실패한다. 삭제된 글은
 * {@code @SQLRestriction}으로 조회되지 않아 PostFacade의 소유자 확인과 PostService의 잠금 조회 어느 쪽에서 실패해도 같은 코드다. 이벤트는
 * 락을 쥔 트랜잭션의 커밋 전에 Outbox에 쌓이므로, Outbox ID 순서로 본 게시글 이벤트의 version이 늘어나야 한다.
 */
class PostFacadeConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final int ROUNDS = 10;
    private static final Long MEMBER_ID = 1L;
    private static final String CREATED = "CREATED";
    private static final String UPDATED = "UPDATED";
    private static final String DELETED = "DELETED";

    @Autowired
    private PostFacade postFacade;

    @Autowired
    private PostService postService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("같은 게시글을 동시에 수정·삭제하면 둘 다 성공하거나 수정만 POST_NOT_FOUND로 실패하고, 삭제 상태로 끝나며 이벤트 version이 늘어난다")
    void concurrentUpdateAndDeleteAreSerialized() throws Exception {
        // given
        List<Long> postIds = new ArrayList<>();
        for (int round = 0; round < ROUNDS; round++) {
            postIds.add(createPost());
        }

        // when
        List<Round> rounds = new ArrayList<>();
        for (Long postId : postIds) {
            rounds.add(updateAndDeleteConcurrently(postId));
        }

        // then
        assertThat(rounds).allSatisfy(round -> {
            assertThat(round.deleteError()).isNull();
            assertThat(isDeleted(round.postId())).isTrue();
            List<PostEvent> events = postEvents(round.postId());
            assertThat(events)
                    .extracting(PostEvent::version)
                    .doesNotHaveDuplicates()
                    .isSorted();
            if (round.updateError() == null) {
                assertThat(events).extracting(PostEvent::eventType).containsExactly(CREATED, UPDATED, DELETED);
            } else {
                assertThat(round.updateError())
                        .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                                .isEqualTo(PostServiceErrorCode.POST_NOT_FOUND));
                assertThat(events).extracting(PostEvent::eventType).containsExactly(CREATED, DELETED);
            }
        });
    }

    private Long createPost() {
        return postService
                .createPost(MEMBER_ID, PostFixture.createDto(List.of()), List.of())
                .postId();
    }

    /** 수정과 삭제를 동시에 출발시키고, 각 요청에서 난 예외를 돌려준다. */
    private Round updateAndDeleteConcurrently(Long postId) throws Exception {
        // 이미지는 바꾸지 않는다(images = null). S3를 거치지 않고 게시글 본문만 수정한다
        PostRequest.UpdateDTO update = PostFixture.updateDto(null);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Throwable> updated =
                    executor.submit(capture(start, () -> postFacade.updatePost(postId, MEMBER_ID, update)));
            Future<Throwable> deleted = executor.submit(capture(start, () -> postFacade.deletePost(postId, MEMBER_ID)));
            start.countDown();
            return new Round(postId, updated.get(30, TimeUnit.SECONDS), deleted.get(30, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private static Callable<Throwable> capture(CountDownLatch start, Callable<?> task) {
        return () -> {
            start.await(10, TimeUnit.SECONDS);
            try {
                task.call();
                return null;
            } catch (Throwable t) {
                return t;
            }
        };
    }

    // 삭제된 게시글은 @SQLRestriction 때문에 JPA로 조회되지 않아 테이블을 직접 읽는다
    private boolean isDeleted(Long postId) {
        return jdbcTemplate.queryForObject("SELECT is_deleted FROM post WHERE id = ?", Boolean.class, postId);
    }

    private List<PostEvent> postEvents(Long postId) {
        return jdbcTemplate.query(
                "SELECT event_type, payload FROM outbox_post WHERE aggregate_type = 'POST' AND aggregate_id = ? "
                        + "AND event_type IN (?, ?, ?) ORDER BY id",
                (rs, rowNum) -> new PostEvent(rs.getString("event_type"), version(rs.getString("payload"))),
                postId,
                CREATED,
                UPDATED,
                DELETED);
    }

    private long version(String payload) {
        try {
            return objectMapper.readTree(payload).get("version").asLong();
        } catch (Exception e) {
            throw new IllegalStateException("Outbox payload를 읽지 못했다: " + payload, e);
        }
    }

    private record Round(Long postId, Throwable updateError, Throwable deleteError) {}

    private record PostEvent(String eventType, long version) {}
}
