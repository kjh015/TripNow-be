package com.traveler.member.domain.member.service.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.traveler.member.global.exception.MemberServiceException;
import com.traveler.member.global.exception.code.MemberServiceErrorCode;
import com.traveler.member.testsupport.IntegrationTestSupport;
import com.traveler.member.testsupport.fixture.MemberFixture;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 같은 로그인 ID로 동시에 가입하면 사전 중복 확인을 함께 통과한 요청도 유니크 제약에서 걸러져 회원이 하나만 생기는지 확인한다.
 *
 * <p>먼저 커밋된 가입을 본 요청은 사전 확인에서 MEMBER_EXISTS_LOGINID로, 사전 확인을 함께 통과한 요청은 INSERT의 중복 키 오류(1062)를
 * 바꾼 MEMBER_ALREADY_EXISTS로 실패한다(MemberCommandService.signUp). 그 밖의 예외(DATABASE_ERROR, 교착 상태 등)는 나오면 안 된다.
 */
class MemberCommandServiceConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final int THREADS = 5;

    @Autowired
    private MemberCommandService memberCommandService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("같은 로그인 ID로 동시에 가입하면 하나만 성공하고 나머지는 MEMBER_EXISTS_LOGINID 또는 MEMBER_ALREADY_EXISTS로 실패한다")
    void onlyOneSignUpSucceedsForSameLoginId() throws Exception {
        // given
        // 다른 테스트가 만든 회원과 겹치지 않는 로그인 ID. 이메일·닉네임은 요청마다 달라 로그인 ID만 겹친다
        String loginId = "race" + ThreadLocalRandom.current().nextInt(100_000_000);

        // when
        List<Throwable> errors = runConcurrently(i -> () -> memberCommandService.signUp(
                MemberFixture.signUpDto(loginId, loginId + "-" + i + "@example.com", loginId + "-" + i)));

        // then
        assertThat(errors).hasSize(THREADS - 1).allSatisfy(error -> assertThat(error)
                .isInstanceOfSatisfying(MemberServiceException.class, e -> assertThat(e.getCode())
                        .isIn(
                                MemberServiceErrorCode.MEMBER_EXISTS_LOGINID,
                                MemberServiceErrorCode.MEMBER_ALREADY_EXISTS)));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM member WHERE login_id = ?", Long.class, loginId))
                .isEqualTo(1);
    }

    private interface TaskFactory {
        Callable<?> create(int index);
    }

    /** 모든 스레드를 동시에 출발시키고, 각 작업에서 난 예외를 모아 돌려준다. */
    private static List<Throwable> runConcurrently(TaskFactory factory) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<Throwable>> futures = IntStream.range(0, THREADS)
                    .mapToObj(i -> executor.submit((Callable<Throwable>) () -> {
                        start.await(10, TimeUnit.SECONDS);
                        try {
                            factory.create(i).call();
                            return null;
                        } catch (Throwable t) {
                            return t;
                        }
                    }))
                    .toList();
            start.countDown();
            List<Throwable> errors = new ArrayList<>();
            for (Future<Throwable> future : futures) {
                Throwable error = future.get(30, TimeUnit.SECONDS);
                if (error != null) {
                    errors.add(error);
                }
            }
            return errors;
        } finally {
            executor.shutdownNow();
        }
    }
}
