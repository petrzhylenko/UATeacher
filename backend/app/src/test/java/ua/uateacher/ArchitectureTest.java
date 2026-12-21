package ua.uateacher;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

/** The package-by-layer rules of the backend (decisions log D-91…D-99). */
@AnalyzeClasses(packages = "ua.uateacher", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest
    static final ArchRule layers = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("Api")
            .definedBy("ua.uateacher.api..")
            .layer("Service")
            .definedBy("ua.uateacher.service..")
            .layer("Persistence")
            .definedBy("ua.uateacher.persistence..")
            .layer("Integration")
            .definedBy("ua.uateacher.integration..")
            .layer("Messaging")
            .definedBy("ua.uateacher.messaging..")
            .layer("Contract")
            .definedBy("ua.uateacher.contract..")
            .layer("Common")
            .definedBy("ua.uateacher.common..")
            .whereLayer("Api")
            .mayNotBeAccessedByAnyLayer()
            .whereLayer("Service")
            .mayOnlyBeAccessedByLayers("Api")
            .whereLayer("Persistence")
            .mayOnlyBeAccessedByLayers("Service")
            .whereLayer("Integration")
            .mayOnlyBeAccessedByLayers("Service", "Api")
            .whereLayer("Messaging")
            .mayOnlyBeAccessedByLayers("Service", "Api")
            .whereLayer("Contract")
            .mayOnlyBeAccessedByLayers("Service", "Api");

    /** API-first (D-99): routes, parameters and statuses come from the generated interfaces, never by hand. */
    @ArchTest
    static final ArchRule controllersImplementTheContract = classes()
            .that()
            .areAnnotatedWith(RestController.class)
            .should()
            .implement(com.tngtech.archunit.base.DescribedPredicate.describe(
                    "a generated contract API interface",
                    (com.tngtech.archunit.core.domain.JavaClass c) ->
                            c.getPackageName().equals("ua.uateacher.contract.api")
                                    || c.getPackageName().equals("ua.uateacher.contract.student.api")))
            .andShould()
            .notBeAnnotatedWith(org.springframework.web.bind.annotation.RequestMapping.class);

    /** Services use the contract's models, not its web interfaces. */
    @ArchTest
    static final ArchRule servicesDoNotUseApiInterfaces = noClasses()
            .that()
            .resideInAPackage("ua.uateacher.service..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("ua.uateacher.contract.api..", "ua.uateacher.contract.student.api..");

    /** Controllers stay thin: no repositories, no entities in their signatures. */
    @ArchTest
    static final ArchRule controllersUseServicesOnly = noClasses()
            .that()
            .areAnnotatedWith(RestController.class)
            .should()
            .dependOnClassesThat()
            .resideInAPackage("ua.uateacher.persistence..");

    @ArchTest
    static final ArchRule serviceImplementationsLiveInImpl = classes()
            .that()
            .areAnnotatedWith(Service.class)
            .should()
            .resideInAPackage("ua.uateacher.service.impl")
            .andShould()
            .haveSimpleNameEndingWith("ServiceImpl")
            .orShould()
            .haveSimpleNameEndingWith("Impl");

    @ArchTest
    static final ArchRule serviceInterfacesAtTheTop = classes()
            .that()
            .resideInAPackage("ua.uateacher.service")
            .and()
            .haveSimpleNameEndingWith("Service")
            .should()
            .beInterfaces();
}
