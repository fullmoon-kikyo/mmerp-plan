package com.factory.mes;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArchitectureTest {
    private static final ArchRule CONTROLLER_BOUNDARY=noClasses().that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..","org.springframework.jdbc..");

    @Test void controllersDoNotUsePersistence() {
        CONTROLLER_BOUNDARY.check(new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.factory.mes"));
    }
    @Test void modulesHaveNoCycles() {
        slices().matching("com.factory.mes.(*)..").should().beFreeOfCycles()
                .check(new ClassFileImporter().importPackages("com.factory.mes"));
    }
    @Test void illegalControllerFixtureIsActuallyRejected() {
        var fixture=new ClassFileImporter().importPackages("architecturefixture");
        assertThatThrownBy(()->CONTROLLER_BOUNDARY.check(fixture)).isInstanceOf(AssertionError.class).hasMessageContaining("ForbiddenController");
    }
}
