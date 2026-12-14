package com.traveler.useractivity;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestController;

/**
 * 모듈 안의 계층 규칙을 확인한다. 모듈 사이 의존은 Gradle이 막으므로 여기서는 다루지 않는다.
 *
 * <p>규칙마다 @DisplayName을 붙이려고 ArchUnit 엔진의 @ArchTest 대신 JUnit 테스트에서 규칙을 직접 검사한다.
 *
 * <p>이 서비스의 메시지 타입은 다른 서비스와 달리 dto.message가 아닌 파이프라인 단계별 message 패키지에 있고, 최상위
 * record(LogPayload, RawLog 등)와 중첩 record를 담는 홀더(SinkMessage)가 섞여 있다. 그래서 message 패키지 전체를 대상으로
 * 최상위 타입과 중첩 타입을 나눠 확인한다.
 */
class ArchitectureTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.traveler.useractivity");

    @Test
    @DisplayName("RestController는 repository 패키지에 의존하지 않는다")
    void restControllersDoNotDependOnRepositories() {
        // when & then
        noClasses()
                .that()
                .areAnnotatedWith(RestController.class)
                .should()
                .dependOnClassesThat()
                .resideInAPackage("..repository..")
                .check(CLASSES);
    }

    @Test
    @DisplayName("message 패키지의 중첩 타입은 record다")
    void nestedMessageTypesAreRecords() {
        // when & then
        classes()
                .that()
                .resideInAPackage("..message..")
                .and()
                .areNestedClasses()
                .should()
                .beRecords()
                .check(CLASSES);
    }

    @Test
    @DisplayName("message 패키지의 최상위 타입은 record이거나 인스턴스 필드 없는 final 홀더 클래스다")
    void topLevelMessageTypesAreRecordsOrHolders() {
        // when & then
        classes()
                .that()
                .resideInAPackage("..message..")
                .and()
                .areTopLevelClasses()
                .should(beRecordOrHolder())
                .check(CLASSES);
    }

    private static ArchCondition<JavaClass> beRecordOrHolder() {
        return new ArchCondition<>("be a record or a final holder class without instance fields") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                boolean holder = javaClass.getModifiers().contains(JavaModifier.FINAL)
                        && javaClass.getFields().stream()
                                .allMatch(field -> field.getModifiers().contains(JavaModifier.STATIC));
                boolean satisfied = javaClass.isRecord() || holder;
                events.add(new SimpleConditionEvent(
                        javaClass,
                        satisfied,
                        javaClass.getName()
                                + (satisfied
                                        ? " is a record or a holder class"
                                        : " is neither a record nor a holder class")));
            }
        };
    }
}
