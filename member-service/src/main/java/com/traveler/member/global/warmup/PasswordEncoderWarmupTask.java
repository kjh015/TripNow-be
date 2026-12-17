package com.traveler.member.global.warmup;

import com.traveler.common.support.readiness.warmup.WarmupTask;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 로그인의 비밀번호 비교(BCrypt)를 기동 직후에 미리 실행한다.
 * BCrypt는 일부러 계산을 무겁게 만든 해시라, JIT 컴파일 전의 첫 비교가 특히 느리다.
 * 로그인은 POST 요청이고 실제 계정이 필요해 웜업 HTTP 요청(조회 GET)으로는 부를 수 없으므로 따로 둔다.
 */
@Component
@RequiredArgsConstructor
public class PasswordEncoderWarmupTask implements WarmupTask {

    private static final String SAMPLE_PASSWORD = "warmup-password";

    private final PasswordEncoder passwordEncoder;

    @Override
    public String name() {
        return "bcrypt";
    }

    @Override
    public void run() {
        String hash = passwordEncoder.encode(SAMPLE_PASSWORD);
        if (!passwordEncoder.matches(SAMPLE_PASSWORD, hash)) {
            throw new IllegalStateException("BCrypt self-check failed");
        }
    }
}
