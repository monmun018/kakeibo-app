package kakeibo.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.JpaRepository;

/** Enforces Mail Import layered dependencies and persistence naming responsibilities. */
@AnalyzeClasses(packages = "kakeibo", importOptions = ImportOption.DoNotIncludeTests.class)
class MailImportArchitectureTest {

    @Test
    void domainAndApplicationDoNotDependOnMailInfrastructureOrPersistenceFrameworks() {
        mailCoreBoundary()
                .check(
                        new ClassFileImporter()
                                .withImportOption(new ImportOption.DoNotIncludeTests())
                                .importPackages("kakeibo"));
    }

    @Test
    void domainIsPureAndFrameworkIndependent() {
        mailDomainBoundary()
                .check(
                        new ClassFileImporter()
                                .withImportOption(new ImportOption.DoNotIncludeTests())
                                .importPackages("kakeibo"));
    }

    @Test
    void springDataRepositoriesHaveAnExplicitJpaSuffix() {
        classes()
                .that()
                .resideInAPackage("..imports.mail.infrastructure.persistence..")
                .and()
                .areAssignableTo(JpaRepository.class)
                .should()
                .haveSimpleNameEndingWith("JpaRepository")
                .check(
                        new ClassFileImporter()
                                .withImportOption(new ImportOption.DoNotIncludeTests())
                                .importPackages("kakeibo"));
    }

    private ArchRule mailCoreBoundary() {
        return noClasses()
                .that()
                .resideInAnyPackage("..imports.mail.domain..", "..imports.mail.application..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "com.google..",
                        "jakarta.persistence..",
                        "org.springframework.data..",
                        "..imports.mail.infrastructure..");
    }

    private ArchRule mailDomainBoundary() {
        return noClasses()
                .that()
                .resideInAPackage("..imports.mail.domain..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "org.springframework..",
                        "jakarta.persistence..",
                        "kakeibo.api..",
                        "..imports.mail.application..",
                        "..imports.mail.infrastructure..");
    }
}
