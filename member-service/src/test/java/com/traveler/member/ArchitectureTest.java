package com.traveler.member;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RestController;

/**
 * 모듈 안의 계층 규칙을 확인한다. 모듈 사이 의존은 Gradle이 막으므로 여기서는 다루지 않는다.
 *
 * <p>규칙마다 @DisplayName을 붙이려고 ArchUnit 엔진의 @ArchTest 대신 JUnit 테스트에서 규칙을 직접 검사한다.
 */
class ArchitectureTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.traveler.member");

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
    @DisplayName("domain 패키지는 integration 패키지에 의존하지 않는다")
    void domainDoesNotDependOnIntegration() {
        // when & then
        noClasses()
                .that()
                .resideInAPackage("..domain..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("..integration..")
                .check(CLASSES);
    }

    @Test
    @DisplayName("dto.message 패키지의 중첩 타입은 record다")
    void nestedMessageTypesAreRecords() {
        // when & then
        classes()
                .that()
                .resideInAPackage("..dto.message..")
                .and()
                .areNestedClasses()
                .should()
                .beRecords()
                .check(CLASSES);
    }
}
