package com.traveler.member.testsupport.fixture;

import com.traveler.member.domain.member.dto.request.MemberRequest;
import com.traveler.member.domain.member.entity.Member;
import com.traveler.member.domain.member.enums.Gender;
import com.traveler.member.domain.member.enums.Provider;
import java.time.LocalDate;
import java.util.UUID;

/** member-service 테스트가 함께 쓰는 회원 데이터. */
public final class MemberFixture {

    /** 카카오 회원의 providerId */
    public static final String KAKAO_PROVIDER_ID = "1234567890";

    private MemberFixture() {}

    /** 일반 가입 회원. id는 원래 DB가 채우지만, Repository를 mock으로 두는 단위 테스트에서는 직접 넣는다. */
    public static Member member(Long id) {
        return Member.builder().id(id).loginId("traveler").nickname("여행자").build();
    }

    /** 탈퇴시킬 회원. 통합 테스트는 DB를 함께 쓰므로 로그인 ID 뒤에 무작위 값을 붙인다. 저장 전이라 id는 비어 있다. */
    public static Member withdrawingMember(String loginIdPrefix) {
        return Member.builder()
                .loginId(loginIdPrefix + "-" + UUID.randomUUID().toString().substring(0, 8))
                .nickname("탈퇴자")
                .build();
    }

    /** 카카오로 가입한 회원 */
    public static Member kakaoMember(Long id) {
        return Member.builder()
                .id(id)
                .provider(Provider.KAKAO)
                .providerId(KAKAO_PROVIDER_ID)
                .email("traveler@example.com")
                .build();
    }

    /** 중복 확인 대상인 로그인 ID·이메일·닉네임만 정한 가입 요청 */
    public static MemberRequest.SignUpDTO signUpDto(String loginId, String email, String nickname) {
        return new MemberRequest.SignUpDTO(
                loginId, "password1!", email, nickname, Gender.MALE, LocalDate.of(1995, 5, 5));
    }
}
