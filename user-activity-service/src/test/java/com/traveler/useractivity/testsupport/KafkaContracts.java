package com.traveler.useractivity.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * 저장소 루트 contracts/kafka의 메시지 계약 파일을 읽는다. 파일 이름(확장자 앞)이 Kafka event-type 헤더 값이다.
 *
 * <p>build.gradle이 contracts 폴더를 테스트 리소스로 더하므로 클래스패스 kafka/{토픽}/{event-type}.json으로 읽힌다.
 */
public final class KafkaContracts {

    private static final String ROOT = "kafka/";
    private static final String EXTENSION = ".json";

    private KafkaContracts() {}

    public static String read(String topic, String eventType) {
        try {
            return new ClassPathResource(ROOT + topic + "/" + eventType + EXTENSION)
                    .getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("계약 파일을 읽지 못했다: " + topic + "/" + eventType, e);
        }
    }

    public static Set<String> eventTypes(String topic) {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver()
                    .getResources("classpath:" + ROOT + topic + "/*" + EXTENSION);
            return Arrays.stream(resources)
                    .map(Resource::getFilename)
                    .map(name -> name.substring(0, name.length() - EXTENSION.length()))
                    .collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException("계약 폴더를 읽지 못했다: " + topic, e);
        }
    }
}
