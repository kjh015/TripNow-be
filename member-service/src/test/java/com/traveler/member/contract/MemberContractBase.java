package com.traveler.member.contract;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.common.api.auth.interceptor.AuthorizationInterceptor;
import com.traveler.common.api.auth.interceptor.UserContextInterceptor;
import com.traveler.common.api.auth.resolver.LoginUserArgumentResolver;
import com.traveler.member.domain.member.controller.MemberController;
import com.traveler.member.domain.member.dto.request.MemberRequest;
import com.traveler.member.domain.member.dto.response.MemberResponse;
import com.traveler.member.domain.member.enums.AvailabilityType;
import com.traveler.member.domain.member.enums.Gender;
import com.traveler.member.domain.member.enums.RoleType;
import com.traveler.member.domain.member.service.command.MemberCommandService;
import com.traveler.member.domain.member.service.query.MemberQueryService;
import com.traveler.member.global.exception.MemberServiceException;
import com.traveler.member.global.exception.code.MemberServiceErrorCode;
import com.traveler.member.global.handler.MemberServiceExceptionAdvice;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * contracts/MemberClient 계약(web-api MemberClient)의 제공자 검증 기반 클래스. Spring Cloud Contract가 계약마다 이 클래스를 상속한
 * 검증 테스트(MemberClientTest)를 만든다. 실제 Controller·ExceptionAdvice와 게이트웨이 내부 헤더를 읽는 인터셉터를 올리고, Service는 mock으로
 * 계약의 요청 값에만 계약의 응답 값을 돌려준다. 요청 DTO 기대값을 정확히 스텁해, 요청 JSON이 같은 DTO로 읽히는지도 함께 확인한다.
 */
@JsonTest
abstract class MemberContractBase {

    private static final Long MEMBER_ID = 1L;
    private static final LocalDate BIRTH_DATE = LocalDate.of(1995, 5, 5);
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");
    private static final Instant DELETED_AT = Instant.parse("2026-10-03T09:00:00.123456Z");

    // standaloneSetup의 기본 변환기는 Boot 설정을 쓰지 않아 날짜를 배열로 쓴다. 운영과 같은 Boot ObjectMapper를 넣는다
    @Autowired
    private ObjectMapper objectMapper;

    private final MemberQueryService memberQueryService = mock(MemberQueryService.class);
    private final MemberCommandService memberCommandService = mock(MemberCommandService.class);

    @BeforeEach
    void setUp() {
        stubCommands();
        stubQueries();
        RestAssuredMockMvc.standaloneSetup(
                MockMvcBuilders.standaloneSetup(new MemberController(memberQueryService, memberCommandService))
                        .setControllerAdvice(new MemberServiceExceptionAdvice())
                        .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                        .setCustomArgumentResolvers(new LoginUserArgumentResolver())
                        // AuthWebConfig와 같은 순서: 내부 헤더로 사용자 정보를 만든 뒤 @RequireAuth를 검사한다
                        .addInterceptors(new UserContextInterceptor(), new AuthorizationInterceptor()));
    }

    private void stubCommands() {
        given(memberCommandService.signUp(new MemberRequest.SignUpDTO(
                        "traveler123", "password123!", "traveler@example.com", "트래블러", Gender.MALE, BIRTH_DATE)))
                .willReturn(new MemberResponse.SignUpDTO(MEMBER_ID, CREATED_AT));
        given(memberCommandService.signUp(new MemberRequest.SignUpDTO(
                        "taken123", "password123!", "taken@example.com", "중복여행자", Gender.FEMALE, BIRTH_DATE)))
                .willThrow(new MemberServiceException(MemberServiceErrorCode.MEMBER_EXISTS_LOGINID));
        given(memberCommandService.withdraw(MEMBER_ID, "access-token-1"))
                .willReturn(new MemberResponse.WithdrawDTO(MEMBER_ID, DELETED_AT));
        given(memberCommandService.updateMember(
                        new MemberRequest.UpdateDTO("새로운트래블러", Gender.FEMALE, LocalDate.of(1996, 6, 6)), MEMBER_ID))
                .willReturn(new MemberResponse.UpdateDTO(MEMBER_ID, UPDATED_AT));
        given(memberCommandService.updatePassword(
                        new MemberRequest.UpdatePasswordDTO("oldPassword123!", "newPassword123!"), MEMBER_ID))
                .willReturn(new MemberResponse.UpdatePasswordDTO(MEMBER_ID, UPDATED_AT));
    }

    private void stubQueries() {
        MemberResponse.ProfileDTO jeju =
                new MemberResponse.ProfileDTO(2L, "제주도여행자", "FEMALE", LocalDate.of(1998, 11, 20), 28);
        MemberResponse.ProfileDTO busan =
                new MemberResponse.ProfileDTO(3L, "부산여행자", "MALE", LocalDate.of(1990, 1, 15), 36);
        given(memberQueryService.getMemberProfiles(Set.of(2L, 3L))).willReturn(List.of(jeju, busan));
        given(memberQueryService.getMemberProfile(2L)).willReturn(jeju);
        given(memberQueryService.getMemberProfile(999L))
                .willThrow(new MemberServiceException(MemberServiceErrorCode.MEMBER_NOT_FOUND));
        given(memberQueryService.getMyProfile(MEMBER_ID))
                .willReturn(new MemberResponse.MyProfileDTO(
                        MEMBER_ID,
                        "traveler123",
                        "traveler@example.com",
                        "트래블러",
                        "MALE",
                        BIRTH_DATE,
                        31,
                        List.of(RoleType.ROLE_USER)));
        given(memberQueryService.checkLoginIdAvailability("traveler123"))
                .willReturn(new MemberResponse.AvailabilityDTO(true, "traveler123", AvailabilityType.AVAILABLE));
        given(memberQueryService.checkEmailAvailability("taken@example.com"))
                .willReturn(
                        new MemberResponse.AvailabilityDTO(false, "taken@example.com", AvailabilityType.DUPLICATED));
        given(memberQueryService.checkNicknameAvailability("트래블러"))
                .willReturn(new MemberResponse.AvailabilityDTO(true, "트래블러", AvailabilityType.AVAILABLE));
    }
}
