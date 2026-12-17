package com.traveler.common.support.readiness.warmup;

/**
 * HTTP 요청으로 데울 수 없는 작업을 기동 직후에 미리 실행한다 (예: 비밀번호 해시 비교).
 * 빈으로 등록하면 {@link WarmupRunner}가 웜업 요청과 함께 실행한다. 실패해도 기동은 계속된다.
 */
public interface WarmupTask {

    /** 로그에 남길 작업 이름 */
    String name();

    void run() throws Exception;
}
