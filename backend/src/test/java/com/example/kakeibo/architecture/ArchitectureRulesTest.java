package com.example.kakeibo.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.example.kakeibo", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

    @ArchTest
    static final ArchRule no_legacy_packages_left =
            noClasses()
                    .should()
                    .resideInAnyPackage(
                            "com.example.kakeibo.ledger..",
                            "com.example.kakeibo.persistence..",
                            "com.example.kakeibo.auth..",
                            "com.example.kakeibo.observability..",
                            "com.example.kakeibo.config..",
                            "com.example.kakeibo.api.service..");

    @ArchTest
    static final ArchRule no_dependencies_to_legacy_packages =
            noClasses()
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.example.kakeibo.ledger..",
                            "com.example.kakeibo.persistence..",
                            "com.example.kakeibo.auth..",
                            "com.example.kakeibo.observability..",
                            "com.example.kakeibo.config..",
                            "com.example.kakeibo.api.service..");

    @ArchTest
    static final ArchRule domain_is_framework_independent =
            noClasses()
                    .that()
                    .resideInAnyPackage("com.example.kakeibo.contexts..domain..", "com.example.kakeibo.sharedkernel..")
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
                    .resideInAPackage("com.example.kakeibo.api.controller..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.example.kakeibo.contexts..infrastructure.persistence..",
                            "com.example.kakeibo.contexts..infrastructure.events..");

    @ArchTest
    static final ArchRule application_does_not_depend_on_api_controllers =
            classes()
                    .that()
                    .resideInAPackage("com.example.kakeibo.contexts..application..")
                    .should()
                    .onlyDependOnClassesThat()
                    .resideOutsideOfPackage("com.example.kakeibo.api.controller..");

    @ArchTest
    static final ArchRule transactions_application_does_not_depend_on_transactions_infrastructure =
            noClasses()
                    .that()
                    .resideInAPackage("com.example.kakeibo.contexts.transactions.application..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("com.example.kakeibo.contexts.transactions.infrastructure..");

    @ArchTest
    static final ArchRule transactions_application_does_not_depend_on_account_or_category_persistence =
            noClasses()
                    .that()
                    .resideInAPackage("com.example.kakeibo.contexts.transactions.application..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.example.kakeibo.contexts.accounts.infrastructure.persistence..",
                            "com.example.kakeibo.contexts.categories.infrastructure.persistence..");

    @ArchTest
    static final ArchRule selected_application_contexts_do_not_depend_on_api_contracts_or_infrastructure =
            noClasses()
                    .that()
                    .resideInAnyPackage(
                            "com.example.kakeibo.contexts.accounts.application..",
                            "com.example.kakeibo.contexts.identity.application..",
                            "com.example.kakeibo.contexts.categories.application..",
                            "com.example.kakeibo.contexts.budgets.application..",
                            "com.example.kakeibo.contexts.transactions.application..",
                            "com.example.kakeibo.contexts.reporting.application..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.example.kakeibo.api.contract..",
                            "com.example.kakeibo.contexts..infrastructure.persistence..",
                            "com.example.kakeibo.contexts..infrastructure.events..",
                            "com.example.kakeibo.contexts..infrastructure.llm..",
                            "com.example.kakeibo.contexts..infrastructure.ocr..");

    @ArchTest
    static final ArchRule imports_and_receipt_application_do_not_depend_on_web_security_or_infrastructure =
            noClasses()
                    .that()
                    .resideInAnyPackage(
                            "com.example.kakeibo.contexts.imports.application..",
                            "com.example.kakeibo.contexts.receipt.application..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.example.kakeibo.api.contract..",
                            "com.example.kakeibo.platform.security..",
                            "com.example.kakeibo.contexts..infrastructure.persistence..",
                            "com.example.kakeibo.contexts..infrastructure.events..",
                            "com.example.kakeibo.contexts..infrastructure.llm..",
                            "com.example.kakeibo.contexts..infrastructure.ocr..",
                            "com.example.kakeibo.contexts..infrastructure.external..",
                            "org.springframework.web..");

    @ArchTest
    static final ArchRule transactions_domain_does_not_depend_on_other_context_domains =
            noClasses()
                    .that()
                    .resideInAPackage("com.example.kakeibo.contexts.transactions.domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.example.kakeibo.contexts.accounts.domain..",
                            "com.example.kakeibo.contexts.categories.domain..",
                            "com.example.kakeibo.contexts.identity.domain..",
                            "com.example.kakeibo.contexts.reporting.domain..",
                            "com.example.kakeibo.contexts.receipt.domain..",
                            "com.example.kakeibo.contexts.imports.domain..",
                            "com.example.kakeibo.contexts.budgets.domain..");
}
