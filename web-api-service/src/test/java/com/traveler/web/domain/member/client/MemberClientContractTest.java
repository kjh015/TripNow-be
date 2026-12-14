package com.traveler.web.domain.member.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.traveler.common.api.auth.context.UserContextHolder;
import com.traveler.common.core.auth.UserContext;
import com.traveler.common.core.response.ApiResponse;
import com.traveler.web.domain.member.client.dto.request.MemberClientRequest;
import com.traveler.web.domain.member.client.dto.response.MemberClientResponse;
import com.traveler.web.domain.member.enums.AvailabilityType;
import com.traveler.web.domain.member.enums.Gender;
import com.traveler.web.domain.member.enums.RoleType;
import com.traveler.web.global.exception.WebApiServiceException;
import com.traveler.web.global.feign.decoder.ServiceErrorCode;
import com.traveler.web.testsupport.FeignContractTestSupport;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.circuitbreaker.NoFallbackAvailableException;

/** member-service contracts/MemberClient 계약의 스텁으로 실제 MemberClient를 호출해, 계약 응답이 web-api DTO로 그대로 읽히는지 확인한다. */
class MemberClientContractTest extends FeignContractTestSupport {

    private static final Long MEMBER_ID = 1L;
    private static final LocalDate BIRTH_DATE = LocalDate.of(1995, 5, 5);
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");
    private static final Instant DELETED_AT = Instant.parse("2026-10-03T09:00:00.123456Z");
    private static final MemberClientResponse.ProfileDTO JEJU_PROFILE =
            new MemberClientResponse.ProfileDTO(2L, "제주도여행자", "FEMALE", LocalDate.of(1998, 11, 20), 28);

    @Autowired
    private MemberClient memberClient;

    // 게이트웨이를 거친 요청처럼 사용자 정보를 두면 FeignAuthInterceptor가 계약이 요구하는 내부 헤더(X-User-Id, X-Access-Token)를 붙인다
    @BeforeEach
    void setUp() {
        UserContextHolder.setContext(UserContext.of(MEMBER_ID, List.of("ROLE_USER"), "access-token-1"));
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    @DisplayName("회원가입하면 생성된 회원 ID와 가입 시각을 받는다")
    void signUpReturnsCreatedMember() {
        // given
        MemberClientRequest.SignUpDTO request = new MemberClientRequest.SignUpDTO(
                "traveler123", "password123!", "traveler@example.com", "트래블러", Gender.MALE, BIRTH_DATE);

        // when
        ApiResponse<MemberClientResponse.SignUpDTO> response = memberClient.signUp(request);

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new MemberClientResponse.SignUpDTO(MEMBER_ID, CREATED_AT)));
    }

    @Test
    @DisplayName("이미 있는 아이디로 회원가입하면 MEMBER409_1 예외로 바뀐다")
    void signUpFailsWhenLoginIdExists() {
        // given
        MemberClientRequest.SignUpDTO request = new MemberClientRequest.SignUpDTO(
                "taken123", "password123!", "taken@example.com", "중복여행자", Gender.FEMALE, BIRTH_DATE);

        // when & then
        // Spring Cloud CircuitBreaker가 FeignErrorDecoder의 예외를 NoFallbackAvailableException으로 감싼다
        assertThatThrownBy(() -> memberClient.signUp(request))
                .isInstanceOf(NoFallbackAvailableException.class)
                .cause()
                .isInstanceOfSatisfying(WebApiServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(new ServiceErrorCode(409, "MEMBER409_1", "이미 존재하는 아이디입니다.")));
    }

    @Test
    @DisplayName("탈퇴하면 회원 ID와 탈퇴 시각을 받는다")
    void withdrawReturnsDeletedAt() {
        // when
        ApiResponse<MemberClientResponse.WithdrawDTO> response = memberClient.withdraw();

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new MemberClientResponse.WithdrawDTO(MEMBER_ID, DELETED_AT)));
    }

    @Test
    @DisplayName("회원 정보를 수정하면 회원 ID와 수정 시각을 받는다")
    void updateMemberReturnsUpdatedAt() {
        // given
        MemberClientRequest.UpdateDTO request =
                new MemberClientRequest.UpdateDTO("새로운트래블러", Gender.FEMALE, LocalDate.of(1996, 6, 6));

        // when
        ApiResponse<MemberClientResponse.UpdateDTO> response = memberClient.updateMember(request);

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new MemberClientResponse.UpdateDTO(MEMBER_ID, UPDATED_AT)));
    }

    @Test
    @DisplayName("비밀번호를 바꾸면 회원 ID와 변경 시각을 받는다")
    void updatePasswordReturnsUpdatedAt() {
        // given
        MemberClientRequest.UpdatePasswordDTO request =
                new MemberClientRequest.UpdatePasswordDTO("oldPassword123!", "newPassword123!");

        // when
        ApiResponse<MemberClientResponse.UpdatePasswordDTO> response = memberClient.updatePassword(request);

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new MemberClientResponse.UpdatePasswordDTO(MEMBER_ID, UPDATED_AT)));
    }

    @Test
    @DisplayName("회원 ID 여러 개로 조회하면 공개 프로필 목록을 받는다")
    void getMemberProfilesReturnsProfiles() {
        // given
        // 계약의 쿼리 순서(memberIds=2&memberIds=3)대로 보내도록 순서 있는 Set을 쓴다
        LinkedHashSet<Long> memberIds = new LinkedHashSet<>(List.of(2L, 3L));

        // when
        ApiResponse<List<MemberClientResponse.ProfileDTO>> response = memberClient.getMemberProfiles(memberIds);

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(List.of(
                        JEJU_PROFILE,
                        new MemberClientResponse.ProfileDTO(3L, "부산여행자", "MALE", LocalDate.of(1990, 1, 15), 36))));
    }

    @Test
    @DisplayName("회원 한 명을 조회하면 공개 프로필을 받는다")
    void getMemberProfileReturnsProfile() {
        // when
        ApiResponse<MemberClientResponse.ProfileDTO> response = memberClient.getMemberProfile(2L);

        // then
        assertThat(response).usingRecursiveComparison().isEqualTo(ok(JEJU_PROFILE));
    }

    @Test
    @DisplayName("없는 회원을 조회하면 MEMBER404_1 예외로 바뀐다")
    void getMemberProfileFailsWhenMemberNotFound() {
        // when & then
        assertThatThrownBy(() -> memberClient.getMemberProfile(999L))
                .isInstanceOf(NoFallbackAvailableException.class)
                .cause()
                .isInstanceOfSatisfying(WebApiServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(new ServiceErrorCode(404, "MEMBER404_1", "요청한 회원을 찾을 수 없습니다.")));
    }

    @Test
    @DisplayName("내 프로필을 조회하면 상세 프로필과 권한 목록을 받는다")
    void getMyProfileReturnsDetailedProfile() {
        // when
        ApiResponse<MemberClientResponse.MyProfileDTO> response = memberClient.getMyProfile();

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new MemberClientResponse.MyProfileDTO(
                        MEMBER_ID,
                        "traveler123",
                        "traveler@example.com",
                        "트래블러",
                        "MALE",
                        BIRTH_DATE,
                        31,
                        List.of(RoleType.ROLE_USER))));
    }

    @Test
    @DisplayName("쓸 수 있는 로그인 ID의 중복을 확인하면 사용 가능과 AVAILABLE을 받는다")
    void checkLoginIdAvailabilityReturnsAvailable() {
        // when
        ApiResponse<MemberClientResponse.AvailabilityDTO> response =
                memberClient.checkLoginIdAvailability("traveler123");

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(
                        ok(new MemberClientResponse.AvailabilityDTO(true, "traveler123", AvailabilityType.AVAILABLE)));
    }

    @Test
    @DisplayName("이미 쓰는 이메일의 중복을 확인하면 사용 불가와 DUPLICATED를 받는다")
    void checkEmailAvailabilityReturnsDuplicated() {
        // when
        ApiResponse<MemberClientResponse.AvailabilityDTO> response =
                memberClient.checkEmailAvailability("taken@example.com");

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new MemberClientResponse.AvailabilityDTO(
                        false, "taken@example.com", AvailabilityType.DUPLICATED)));
    }

    @Test
    @DisplayName("쓸 수 있는 닉네임의 중복을 확인하면 사용 가능과 AVAILABLE을 받는다")
    void checkNicknameAvailabilityReturnsAvailable() {
        // when
        ApiResponse<MemberClientResponse.AvailabilityDTO> response = memberClient.checkNicknameAvailability("트래블러");

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new MemberClientResponse.AvailabilityDTO(true, "트래블러", AvailabilityType.AVAILABLE)));
    }
}
