package kakeibo.architecture;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Enforces production class and interface naming conventions across the backend codebase.
 *
 * <p>Rejects production types whose simple names contain "Canonical" or end with
 * "ApplicationService", "Utils", "Helper", or "Common".
 */
@AnalyzeClasses(packages = "kakeibo", importOptions = ImportOption.DoNotIncludeTests.class)
class NamingConventionTest {

    @ArchTest
    static final ArchRule no_production_classes_with_canonical_in_name =
            noClasses().should().haveSimpleNameContaining("Canonical");

    @ArchTest
    static final ArchRule no_production_classes_ending_with_application_service =
            noClasses().should().haveSimpleNameEndingWith("ApplicationService");

    @ArchTest
    static final ArchRule no_production_classes_ending_with_utils =
            noClasses().should().haveSimpleNameEndingWith("Utils");

    @ArchTest
    static final ArchRule no_production_classes_ending_with_helper =
            noClasses().should().haveSimpleNameEndingWith("Helper");

    @ArchTest
    static final ArchRule no_production_classes_ending_with_common =
            noClasses().should().haveSimpleNameEndingWith("Common");

    @ArchTest
    static final ArchRule no_refresh_token_store_port =
            noClasses().should().haveSimpleName("RefreshTokenStorePort");

    @ArchTest
    static final ArchRule no_password_reset_token_store_port =
            noClasses().should().haveSimpleName("PasswordResetTokenStorePort");

    @ArchTest
    static final ArchRule no_bank_source_registry_port_or_adapter_names =
            noClasses()
                    .should()
                    .haveSimpleName("BankSourceRegistryPort")
                    .orShould()
                    .haveSimpleName("MongoBankSourceRegistryAdapter");

    @ArchTest
    static final ArchRule no_receipt_configuration_or_preview_token_port_adapter_names =
            noClasses()
                    .should()
                    .haveSimpleName("ReceiptConfigurationPort")
                    .orShould()
                    .haveSimpleName("ReceiptConfigurationAdapter")
                    .orShould()
                    .haveSimpleName("ReceiptPreviewTokenPort")
                    .orShould()
                    .haveSimpleName("ReceiptPreviewTokenAdapter");

    @ArchTest
    static final ArchRule context_spring_data_repositories_end_with_jpa_repository =
            classes()
                    .that()
                    .resideInAPackage("kakeibo.contexts..infrastructure.persistence..")
                    .and()
                    .areAssignableTo(JpaRepository.class)
                    // Internal persistence-only tables in reporting and ledger.transaction that have no
                    // separate domain/application Repository contract of the same name.
                    .and()
                    .doNotHaveFullyQualifiedName(
                            "kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCategorySnapshotRepository")
                    .and()
                    .doNotHaveFullyQualifiedName(
                            "kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCurrencySnapshotRepository")
                    .and()
                    .doNotHaveFullyQualifiedName(
                            "kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionSourceMetadataRepository")
                    .and()
                    .doNotHaveFullyQualifiedName(
                            "kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionCommandRepository")
                    .should()
                    .haveSimpleNameEndingWith("JpaRepository");

    @ArchTest
    static final ArchRule receipt_persistence_contracts_end_with_repository =
            classes()
                    .that()
                    .resideInAnyPackage(
                            "kakeibo.contexts.receipt.domain",
                            "kakeibo.contexts.receipt.application")
                    .and()
                    .areTopLevelClasses()
                    .and()
                    .areInterfaces()
                    .should()
                    .haveSimpleNameEndingWith("Repository");

    @ArchTest
    static final ArchRule receipt_persistence_repository_implementations_follow_jpa_prefix_convention =
            classes()
                    .that()
                    .resideInAPackage("kakeibo.contexts.receipt.infrastructure.persistence..")
                    .and()
                    .areNotInterfaces()
                    .and()
                    .implement(
                            resideInAnyPackage(
                                    "kakeibo.contexts.receipt.domain..",
                                    "kakeibo.contexts.receipt.application.."))
                    .should()
                    .haveSimpleNameStartingWith("Jpa")
                    .andShould()
                    .haveSimpleNameEndingWith("Repository");
}
