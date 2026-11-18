package com.factory.mes;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.core.domain.JavaClass;
import org.junit.jupiter.api.Test;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArchitectureTest {
    private static final ArchRule CONTROLLER_BOUNDARY=noClasses().that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..","org.springframework.jdbc..");

    private static String module(String packageName,String root) {
        if(!packageName.startsWith(root+"."))return null;
        return packageName.substring(root.length()+1).split("\\.")[0];
    }
    private static ArchRule persistenceBoundary(String root) {
        return classes().that().resideInAPackage(root+"..")
                .should(new ArchCondition<JavaClass>("keep internal persistence inside its owning module") {
                    @Override public void check(JavaClass source,ConditionEvents events) {
                        String owner=module(source.getPackageName(),root);
                        if(owner==null)return;
                        for(var dependency:source.getDirectDependenciesFromSelf()) {
                            JavaClass target=dependency.getTargetClass();
                            String targetOwner=module(target.getPackageName(),root);
                            if(targetOwner!=null && !owner.equals(targetOwner)
                                    && (target.getPackageName().contains(".infrastructure")
                                    || target.getSimpleName().endsWith("Mapper")
                                    || target.getSimpleName().endsWith("Repository"))) {
                                events.add(SimpleConditionEvent.violated(source,dependency.getDescription()));
                            }
                        }
                    }
                });
    }

    @Test void controllersDoNotUsePersistence() {
        CONTROLLER_BOUNDARY.check(new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.factory.mes"));
    }
    @Test void modulesHaveNoCycles() {
        slices().matching("com.factory.mes.(*)..").should().beFreeOfCycles()
                .check(new ClassFileImporter().importPackages("com.factory.mes"));
    }
    @Test void modulesDoNotAccessAnotherModulesPersistence() {
        persistenceBoundary("com.factory.mes").check(new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.factory.mes"));
    }
    @Test void crossModulePersistenceFixtureIsRejectedAndPublicQueryIsAllowed() {
        var rule=persistenceBoundary("architecturefixture.boundary");
        var importer=new ClassFileImporter();
        assertThatThrownBy(()->rule.check(importer.importClasses(
                architecturefixture.boundary.workflow.ForbiddenWorkflowCaller.class)))
                .isInstanceOf(AssertionError.class).hasMessageContaining("InternalUserRepository");
        rule.check(importer.importClasses(architecturefixture.boundary.workflow.AllowedWorkflowCaller.class));
    }
    @Test void illegalControllerFixtureIsActuallyRejected() {
        var fixture=new ClassFileImporter().importPackages("architecturefixture");
        assertThatThrownBy(()->CONTROLLER_BOUNDARY.check(fixture)).isInstanceOf(AssertionError.class).hasMessageContaining("ForbiddenController");
    }
}
