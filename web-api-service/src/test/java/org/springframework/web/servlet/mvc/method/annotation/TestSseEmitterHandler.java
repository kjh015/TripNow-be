package org.springframework.web.servlet.mvc.method.annotation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.http.MediaType;

/**
 * 서블릿 비동기 요청 없이 {@link ResponseBodyEmitter}를 초기화해, 보낸 이벤트를 모으고 완료·타임아웃·오류 콜백을 테스트에서 직접 일으킨다.
 *
 * <p>대상 코드가 emitter를 직접 만들어 mock으로 바꿀 수 없고, 콜백은 초기화 때 넘기는 {@code Handler}로만 호출된다.
 * {@code initialize}와 {@code Handler}가 package-private이라 가이드 2장 4번(testsupport 패키지)과 달리 이 패키지에 둔다.
 */
public final class TestSseEmitterHandler implements ResponseBodyEmitter.Handler {

    // 초기화 전에 보낸 이벤트들은 초기화 때 한 번에 넘어오므로 이벤트별로 나누지 않고 조각을 이어 둔다
    private final List<Object> parts = new ArrayList<>();
    private Runnable timeoutCallback;
    private Runnable completionCallback;
    private Consumer<Throwable> errorCallback;
    private boolean failSends;

    private TestSseEmitterHandler() {}

    /** emitter를 초기화한다. 초기화 전에 보낸 이벤트도 이때 넘어와 기록된다. */
    public static TestSseEmitterHandler attach(ResponseBodyEmitter emitter) throws IOException {
        TestSseEmitterHandler handler = new TestSseEmitterHandler();
        emitter.initialize(handler);
        return handler;
    }

    /** 이후 전송을 클라이언트 연결이 끊긴 것처럼 {@link IOException}으로 실패시킨다. */
    public void failSends() {
        this.failSends = true;
    }

    /** 보낸 순서대로 이벤트마다 첫 줄. 이름이 있는 이벤트는 {@code event:이름}, 주석 이벤트는 {@code :주석}이다. */
    public List<String> eventHeads() {
        return parts.stream()
                .filter(TestSseEmitterHandler::isEventHead)
                .map(part -> part.toString().lines().findFirst().orElseThrow())
                .toList();
    }

    /** 이름이 {@code eventName}인 마지막 이벤트의 data 값 */
    public Object lastDataOf(String eventName) {
        String head = "event:" + eventName + "\n";
        for (int i = parts.size() - 2; i >= 0; i--) {
            if (parts.get(i) instanceof String text && text.startsWith(head)) {
                return parts.get(i + 1);
            }
        }
        throw new IllegalStateException("보낸 이벤트가 없다: " + eventName + ", 보낸 이벤트: " + eventHeads());
    }

    // SseEventBuilder는 이벤트의 첫 조각을 "event:이름\ndata:" 또는 ":주석\n\n" 문자열로 만든다
    private static boolean isEventHead(Object part) {
        return part instanceof String text && (text.startsWith("event:") || text.startsWith(":"));
    }

    public void fireCompletion() {
        completionCallback.run();
    }

    public void fireTimeout() {
        timeoutCallback.run();
    }

    public void fireError(Throwable error) {
        errorCallback.accept(error);
    }

    @Override
    public void send(Object data, MediaType mediaType) throws IOException {
        send(Set.of(new ResponseBodyEmitter.DataWithMediaType(data, mediaType)));
    }

    @Override
    public void send(Set<ResponseBodyEmitter.DataWithMediaType> items) throws IOException {
        if (failSends) {
            throw new IOException("client disconnected");
        }
        items.forEach(item -> parts.add(item.getData()));
    }

    @Override
    public void complete() {}

    @Override
    public void completeWithError(Throwable failure) {}

    @Override
    public void onTimeout(Runnable callback) {
        this.timeoutCallback = callback;
    }

    @Override
    public void onError(Consumer<Throwable> callback) {
        this.errorCallback = callback;
    }

    @Override
    public void onCompletion(Runnable callback) {
        this.completionCallback = callback;
    }
}
