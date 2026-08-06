package kakeibo.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "kakeibo", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

  @ArchTest
  static final ArchRule no_legacy_packages_left =
      noClasses()
          .should()
          .resideInAnyPackage(
              "kakeibo.ledger..",
              "kakeibo.persistence..",
              "kakeibo.auth..",
              "kakeibo.observability..",
              "kakeibo.config..",
              "kakeibo.api.service..");

  @ArchTest
  static final ArchRule no_dependencies_to_legacy_packages =
      noClasses()
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.ledger..",
              "kakeibo.persistence..",
              "kakeibo.auth..",
              "kakeibo.observability..",
              "kakeibo.config..",
              "kakeibo.api.service..");

  @ArchTest
  static final ArchRule domain_is_framework_independent =
      noClasses()
          .that()
          .resideInAnyPackage("kakeibo.contexts..domain..", "kakeibo.sharedkernel..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..",
              "org.springframework.web..",
              "org.springframework.data..",
              "jakarta.persistence..");

  @ArchTest
  static final ArchRule api_controllers_do_not_access_infrastructure_persistence_directly =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.api.controller..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.contexts..infrastructure.persistence..",
              "kakeibo.contexts..infrastructure.events..");

  @ArchTest
  static final ArchRule application_does_not_depend_on_api_controllers =
      classes()
          .that()
          .resideInAPackage("kakeibo.contexts..application..")
          .should()
          .onlyDependOnClassesThat()
          .resideOutsideOfPackage("kakeibo.api.controller..");

  @ArchTest
  static final ArchRule transactions_application_does_not_depend_on_transactions_infrastructure =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.transactions.application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("kakeibo.contexts.transactions.infrastructure..");

  @ArchTest
  static final ArchRule
      transactions_application_does_not_depend_on_account_or_category_persistence =
          noClasses()
              .that()
              .resideInAPackage("kakeibo.contexts.transactions.application..")
              .should()
              .dependOnClassesThat()
              .resideInAnyPackage(
                  "kakeibo.contexts.accounts.infrastructure.persistence..",
                  "kakeibo.contexts.categories.infrastructure.persistence..");

  @ArchTest
  static final ArchRule
      selected_application_contexts_do_not_depend_on_api_contracts_or_infrastructure =
          noClasses()
              .that()
              .resideInAnyPackage(
                  "kakeibo.contexts.accounts.application..",
                  "kakeibo.contexts.identity.application..",
                  "kakeibo.contexts.categories.application..",
                  "kakeibo.contexts.budgets.application..",
                  "kakeibo.contexts.transactions.application..",
                  "kakeibo.contexts.reporting.application..")
              .should()
              .dependOnClassesThat()
              .resideInAnyPackage(
                  "kakeibo.api.contract..",
                  "kakeibo.contexts..infrastructure.persistence..",
                  "kakeibo.contexts..infrastructure.events..",
                  "kakeibo.contexts..infrastructure.llm..",
                  "kakeibo.contexts..infrastructure.ocr..");

  @ArchTest
  static final ArchRule
      imports_and_receipt_application_do_not_depend_on_web_security_or_infrastructure =
          noClasses()
              .that()
              .resideInAnyPackage(
                  "kakeibo.contexts.imports.application..",
                  "kakeibo.contexts.receipt.application..")
              .should()
              .dependOnClassesThat()
              .resideInAnyPackage(
                  "kakeibo.api.contract..",
                  "kakeibo.platform.security..",
                  "kakeibo.contexts..infrastructure.persistence..",
                  "kakeibo.contexts..infrastructure.events..",
                  "kakeibo.contexts..infrastructure.llm..",
                  "kakeibo.contexts..infrastructure.ocr..",
                  "kakeibo.contexts..infrastructure.external..",
                  "org.springframework.web..");

  @ArchTest
  static final ArchRule transactions_domain_does_not_depend_on_other_context_domains =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.transactions.domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.contexts.accounts.domain..",
              "kakeibo.contexts.categories.domain..",
              "kakeibo.contexts.identity.domain..",
              "kakeibo.contexts.reporting.domain..",
              "kakeibo.contexts.receipt.domain..",
              "kakeibo.contexts.imports.domain..",
              "kakeibo.contexts.budgets.domain..");
}
