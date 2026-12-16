package com.traveler.common.support.readiness.warmup;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 기동 직후 웜업 설정. 서비스마다 다른 값(paths·headers)은 각 서비스의 application.yml에 둔다.
 *
 * <pre>
 * app:
 *   warmup:
 *     paths:                      # 자기 자신(localhost:서버 포트)에 보낼 GET 요청. 조회만 하고 데이터를 바꾸지 않는 경로만 넣는다
 *       - /v1/search/posts/feed
 *     headers:                    # 모든 웜업 요청에 붙일 헤더
 *       X-User-Roles: ROLE_ADMIN
 * </pre>
 */
@ConfigurationProperties(prefix = "app.warmup")
public class WarmupProperties {

    /** 웜업을 실행할지 여부. 테스트 프로필에서는 끈다 */
    private boolean enabled = true;

    /** 경로·작업마다 반복할 횟수. 첫 회차에서 지연 초기화와 스왑 읽기를 치르고, 이후 회차는 같은 경로를 반복해 JIT 컴파일이 진행될 기회를 준다 */
    private int iterations = 3;

    /** 웜업 요청 하나의 응답 대기 시간 */
    private Duration requestTimeout = Duration.ofSeconds(10);

    /** 웜업 전체 시간 상한. 넘으면 남은 단계를 건너뛰고 준비 완료로 넘어간다 (기동 시간과 합쳐 컨테이너 헬스체크 startPeriod, 게이트웨이는 ALB 헬스체크 유예 기간 안에 끝나야 한다) */
    private Duration maxDuration = Duration.ofSeconds(60);

    /** 자기 자신에게 보낼 GET 요청 경로(쿼리 문자열 포함) */
    private List<String> paths = new ArrayList<>();

    /** 모든 웜업 요청에 붙일 헤더 */
    private Map<String, String> headers = new LinkedHashMap<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getIterations() {
        return iterations;
    }

    public void setIterations(int iterations) {
        this.iterations = iterations;
    }

    public Duration getRequestTimeout() {
        return requestTimeout;
    }

    public void setRequestTimeout(Duration requestTimeout) {
        this.requestTimeout = requestTimeout;
    }

    public Duration getMaxDuration() {
        return maxDuration;
    }

    public void setMaxDuration(Duration maxDuration) {
        this.maxDuration = maxDuration;
    }

    public List<String> getPaths() {
        return paths;
    }

    public void setPaths(List<String> paths) {
        this.paths = paths;
    }

    public Map<String, String> getHeaders() {
        return headers;
    }

    public void setHeaders(Map<String, String> headers) {
        this.headers = headers;
    }
}
