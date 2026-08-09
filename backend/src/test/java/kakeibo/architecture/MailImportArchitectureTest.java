package kakeibo.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/** Enforces the hexagonal boundary of the provider-extensible Mail Import core. */
@AnalyzeClasses(packages = "kakeibo", importOptions = ImportOption.DoNotIncludeTests.class)
class MailImportArchitectureTest {

  @Test
  void domainAndApplicationDoNotDependOnMailAdaptersOrFrameworks() {
    mailCoreBoundary()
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
            "..imports.mail.infrastructure.gmail..",
            "..imports.mail.infrastructure.provider.mercari..");
  }
}
