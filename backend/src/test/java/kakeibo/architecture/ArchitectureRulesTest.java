package kakeibo.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "kakeibo", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

  @ArchTest
  static final ArchRule context_slices_are_free_of_cycles =
      slices().matching("kakeibo.contexts.(*)..").should().beFreeOfCycles();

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
  static final ArchRule no_legacy_financial_context_packages =
      noClasses()
          .should()
          .resideInAnyPackage(
              "kakeibo.contexts.accounts..",
              "kakeibo.contexts.categories..",
              "kakeibo.contexts.transactions..",
              "kakeibo.contexts.budgets..");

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
  static final ArchRule application_does_not_depend_on_delivery_or_persistence =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts..application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.api..",
              "org.springframework.security..",
              "kakeibo.contexts..infrastructure.persistence..",
              "kakeibo.contexts..persistence..");

  @ArchTest
  static final ArchRule contexts_do_not_depend_on_identity_persistence =
      noClasses()
          .that()
          .resideOutsideOfPackage("kakeibo.contexts.identity..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("kakeibo.contexts.identity.infrastructure.persistence..");

  @ArchTest
  static final ArchRule ledger_does_not_depend_on_reporting =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.ledger..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("kakeibo.contexts.reporting..");

  @ArchTest
  static final ArchRule reporting_does_not_depend_on_ledger_persistence =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.reporting..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("kakeibo.contexts.ledger..infrastructure.persistence..");

  @ArchTest
  static final ArchRule imports_do_not_depend_on_other_context_persistence =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.imports..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.contexts.ledger..infrastructure.persistence..",
              "kakeibo.contexts.identity..infrastructure.persistence..",
              "kakeibo.contexts.reporting..infrastructure.persistence..");

  @ArchTest
  static final ArchRule receipt_does_not_depend_on_other_context_persistence =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.receipt..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.contexts.ledger..infrastructure.persistence..",
              "kakeibo.contexts.identity..infrastructure.persistence..",
              "kakeibo.contexts.reporting..infrastructure.persistence..");

  @ArchTest
  static final ArchRule no_legacy_receipt_workflow_package =
      noClasses().should().resideInAPackage("kakeibo.contexts.receipt.workflow..");

  @ArchTest
  static final ArchRule receipt_application_does_not_depend_on_infrastructure =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.receipt.application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.contexts.receipt.infrastructure..",
              "jakarta.persistence..",
              "org.springframework.data..");

  @ArchTest
  static final ArchRule transaction_application_does_not_depend_on_transaction_infrastructure =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.ledger.transaction.application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("kakeibo.contexts.ledger.transaction.infrastructure..");

  @ArchTest
  static final ArchRule transaction_application_does_not_depend_on_account_or_category_persistence =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.ledger.transaction.application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.contexts.ledger.account.infrastructure.persistence..",
              "kakeibo.contexts.ledger.category.infrastructure.persistence..");

  @ArchTest
  static final ArchRule transaction_domain_does_not_depend_on_other_context_domains =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.ledger.transaction.domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.contexts.ledger.account.domain..",
              "kakeibo.contexts.ledger.category.domain..",
              "kakeibo.contexts.identity.domain..",
              "kakeibo.contexts.reporting.domain..",
              "kakeibo.contexts.receipt.domain..",
              "kakeibo.contexts.imports.domain..",
              "kakeibo.contexts.ledger.budget.domain..");

  @ArchTest
  static final ArchRule account_domain_does_not_depend_on_other_ledger_feature_domains =
      noClasses()
          .that()
          .resideInAPackage("kakeibo.contexts.ledger.account.domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "kakeibo.contexts.ledger.transaction.domain..",
              "kakeibo.contexts.ledger.category.domain..",
              "kakeibo.contexts.ledger.budget.domain..");
}
