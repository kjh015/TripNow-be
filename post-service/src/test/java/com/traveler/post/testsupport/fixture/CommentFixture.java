package com.traveler.post.testsupport.fixture;

import com.traveler.post.domain.comment.entity.Comment;
import com.traveler.post.domain.post.entity.Post;

/** post-service 테스트가 함께 쓰는 댓글 데이터. */
public final class CommentFixture {

    private CommentFixture() {}

    /** id까지 정한 삭제되지 않은 댓글. Repository를 mock으로 두는 단위 테스트에서 저장된 댓글처럼 쓴다. */
    public static Comment comment(Long id, Long memberId, Post post, int star) {
        return Comment.builder()
                .id(id)
                .memberId(memberId)
                .post(post)
                .content("댓글")
                .star(star)
                .build();
    }
}
