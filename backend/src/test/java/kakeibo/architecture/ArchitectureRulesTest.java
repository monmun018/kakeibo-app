package kakeibo.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Map;
import java.util.Set;

/** Enforces pragmatic layered boundaries, context isolation, and dependency direction. */
@AnalyzeClasses(packages = "kakeibo", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

    @ArchTest
    static final ArchRule context_domain_slices_are_free_of_cycles =
            slices().matching("kakeibo.contexts.(*)..domain..").should().beFreeOfCycles();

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
    static final ArchRule domain_is_framework_application_and_infrastructure_independent =
            noClasses()
                    .that()
                    .resideInAnyPackage("kakeibo.contexts..domain..", "kakeibo.sharedkernel..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "org.springframework..",
                            "jakarta.persistence..",
                            "com.fasterxml.jackson..",
                            "tools.jackson..",
                            "kakeibo.api..",
                            "kakeibo.contexts..application..",
                            "kakeibo.contexts..infrastructure..");

    @ArchTest
    static final ArchRule domain_and_sharedkernel_do_not_depend_on_jackson =
            noClasses()
                    .that()
                    .resideInAnyPackage("kakeibo.contexts..domain..", "kakeibo.sharedkernel..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("com.fasterxml.jackson..", "tools.jackson..");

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
                            "org.springframework.jdbc..",
                            "kakeibo.contexts..infrastructure.persistence..",
                            "kakeibo.contexts..persistence..");

    @ArchTest
    static final ArchRule contexts_do_not_depend_on_identity_persistence =
            noClasses()
                    .that()
                    .resideOutsideOfPackage("kakeibo.contexts.identity..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("kakeibo.contexts.identity..infrastructure.persistence..");

    @ArchTest
    static final ArchRule contexts_use_identity_directory_instead_of_internal_user_repository =
            noClasses()
                    .that()
                    .resideOutsideOfPackage("kakeibo.contexts.identity..")
                    .should()
                    .dependOnClassesThat()
                    .haveFullyQualifiedName("kakeibo.contexts.identity.user.domain.IdentityUserRepository");

    @ArchTest
    static final ArchRule identity_user_domain_is_internal_to_identity =
            noClasses()
                    .that()
                    .resideOutsideOfPackage("kakeibo.contexts.identity..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("kakeibo.contexts.identity.user.domain..");

    @ArchTest
    static final ArchRule ledger_does_not_depend_on_receipt_imports_or_reporting =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.ledger..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "kakeibo.contexts.receipt..",
                            "kakeibo.contexts.imports..",
                            "kakeibo.contexts.reporting..");

    @ArchTest
    static final ArchRule reporting_does_not_depend_on_ledger_persistence =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.reporting..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("kakeibo.contexts.ledger..infrastructure.persistence..");

    @ArchTest
    static final ArchRule
            reporting_application_does_not_depend_on_ledger_aggregate_repositories_or_domain_aggregates =
                    noClasses()
                            .that()
                            .resideInAPackage("kakeibo.contexts.reporting.application..")
                            .should()
                            .dependOnClassesThat()
                            .haveFullyQualifiedName("kakeibo.contexts.ledger.account.domain.AccountRepository")
                            .orShould()
                            .dependOnClassesThat()
                            .haveFullyQualifiedName("kakeibo.contexts.ledger.category.domain.CategoryRepository")
                            .orShould()
                            .dependOnClassesThat()
                            .haveFullyQualifiedName("kakeibo.contexts.ledger.account.domain.WalletAccount")
                            .orShould()
                            .dependOnClassesThat()
                            .haveFullyQualifiedName("kakeibo.contexts.ledger.category.domain.Category");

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
    static final ArchRule statement_application_does_not_reach_into_ledger_aggregate_repositories =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.imports.statement.application..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "kakeibo.contexts.ledger.account.domain..",
                            "kakeibo.contexts.ledger.category.domain..");

    @ArchTest
    static final ArchRule statement_commands_do_not_use_ledger_read_repository_for_mutation =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.imports.statement.application..")
                    .should()
                    .dependOnClassesThat()
                    .haveFullyQualifiedName(
                            "kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository");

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
    static final ArchRule no_legacy_receipt_domain_model_package =
            noClasses().should().resideInAPackage("kakeibo.contexts.receipt.domain.model..");

    @ArchTest
    static final ArchRule no_legacy_imports_layer_first_packages =
            noClasses()
                    .should()
                    .resideInAnyPackage(
                            "kakeibo.contexts.imports.application.mufg..",
                            "kakeibo.contexts.imports.domain.mufg..",
                            "kakeibo.contexts.imports.infrastructure.csv.mufg..",
                            "kakeibo.contexts.imports.application.rules..",
                            "kakeibo.contexts.imports.domain.rules..",
                            "kakeibo.contexts.imports.infrastructure.persistence.rules..");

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
                            "kakeibo.contexts.identity..domain..",
                            "kakeibo.contexts.reporting..domain..",
                            "kakeibo.contexts.receipt..domain..",
                            "kakeibo.contexts.imports..domain..",
                            "kakeibo.contexts.ledger.budget.domain..");

    @ArchTest
    static final ArchRule transaction_domain_is_pure_and_representation_independent =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.ledger.transaction.domain..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage(
                            "com.fasterxml.jackson..",
                            "kakeibo.api..",
                            "kakeibo.contexts.ledger.transaction.application..",
                            "kakeibo.contexts.ledger.transaction.infrastructure..");

    @ArchTest
    static final ArchRule ledger_does_not_depend_on_identity_auth_application =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.ledger..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("kakeibo.contexts.identity.auth.application..");

    @ArchTest
    static final ArchRule budget_does_not_depend_on_notifications =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.ledger.budget..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("kakeibo.contexts.notifications..");

    @ArchTest
    static final ArchRule ledger_does_not_depend_on_notifications =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.ledger..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("kakeibo.contexts.notifications..");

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

    private static final String CONTEXTS_PREFIX = "kakeibo.contexts.";

    /**
     * Explicit allowlist of public cross-context contracts per bounded context. Every direct
     * dependency originating in another bounded context must target one of these declared public
     * contracts (application services/commands/queries/events or explicit shared value objects);
     * internal repositories, entities/aggregates, persistence adapters, and internal services are
     * rejected by default.
     */
    private static final Map<String, Set<String>> PUBLIC_CONTEXT_CONTRACTS =
            Map.of(
                    "identity",
                    Set.of(
                            "kakeibo.contexts.identity.user.application.IdentityUserDirectory",
                            "kakeibo.contexts.identity.user.application.UserRegisteredEvent"),
                    "ledger",
                    Set.of(
                            "kakeibo.contexts.ledger.account.application.AccountCommandService",
                            "kakeibo.contexts.ledger.account.application.AccountDeletedReportRebuildEvent",
                            "kakeibo.contexts.ledger.account.application.AccountDeletionBackupVerifier",
                            "kakeibo.contexts.ledger.account.application.AccountQueryService",
                            "kakeibo.contexts.ledger.account.application.AccountTransactionsPurging",
                            "kakeibo.contexts.ledger.account.domain.AccountProvider",
                            "kakeibo.contexts.ledger.account.domain.AccountType",
                            "kakeibo.contexts.ledger.budget.application.BudgetThresholdReachedV1",
                            "kakeibo.contexts.ledger.category.application.CategoryCommandService",
                            "kakeibo.contexts.ledger.category.application.CategoryQueryService",
                            "kakeibo.contexts.ledger.category.application.CategoryReportRebuildEvent",
                            "kakeibo.contexts.ledger.transaction.application.DeleteEntryCommand",
                            "kakeibo.contexts.ledger.transaction.application.ImportedTransactionDuplicateChecker",
                            "kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver",
                            "kakeibo.contexts.ledger.transaction.application.ImportedTransactionValidator",
                            "kakeibo.contexts.ledger.transaction.application.ListTransactionsQuery",
                            "kakeibo.contexts.ledger.transaction.application.PageResult",
                            "kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand",
                            "kakeibo.contexts.ledger.transaction.application.RecordEntryCommand",
                            "kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand",
                            "kakeibo.contexts.ledger.transaction.application.RecordTransferCommand",
                            "kakeibo.contexts.ledger.transaction.application.ResetImportedTransactionCommand",
                            "kakeibo.contexts.ledger.transaction.application.TransactionCommandResult",
                            "kakeibo.contexts.ledger.transaction.application.TransactionCommands",
                            "kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1",
                            "kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository",
                            "kakeibo.contexts.ledger.transaction.application.TransactionQueryService",
                            "kakeibo.contexts.ledger.transaction.application.TransactionReadItem",
                            "kakeibo.contexts.ledger.transaction.application.TransactionReportRebuildEvent",
                            "kakeibo.contexts.ledger.transaction.application.ValidateImportedTransactionCommand",
                            "kakeibo.contexts.ledger.transaction.application.ValidateTransactionCategoryCommand",
                            "kakeibo.contexts.ledger.transaction.domain.Money",
                            "kakeibo.contexts.ledger.transaction.domain.PostingStatus",
                            "kakeibo.contexts.ledger.transaction.domain.TransactionSource",
                            "kakeibo.contexts.ledger.transaction.domain.TransactionType"),
                    "imports",
                    Set.of(
                            "kakeibo.contexts.imports.application.port.BankSourceRegistry",
                            "kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1"),
                    "receipt",
                    Set.of("kakeibo.contexts.receipt.application.ReceiptReadyForReviewV1"),
                    "dataportability",
                    Set.of(
                            "kakeibo.contexts.dataportability.backup.application.BackupRestoreReportRebuildEvent",
                            "kakeibo.contexts.dataportability.shared.application.ExportJobCompletedV1",
                            "kakeibo.contexts.dataportability.shared.application.ExportJobFailedV1",
                            "kakeibo.contexts.dataportability.shared.domain.ExportType"));

    private static final String TRANSACTION_REVIEW_DECISION =
            "kakeibo.contexts.ledger.transaction.domain.Transaction$EntryReviewDecision";

    private static final Set<String> BACKUP_LEDGER_PERSISTENCE_BRIDGES =
            Set.of(
                    "kakeibo.contexts.dataportability.backup.infrastructure.BackupRestoreExecutor",
                    "kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter");

    private static final Set<String> BACKUP_ALLOWED_LEDGER_PERSISTENCE_TARGETS =
            Set.of(
                    "kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity",
                    "kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository",
                    "kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetEntity",
                    "kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetJpaRepository",
                    "kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity",
                    "kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository",
                    "kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository",
                    "kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity",
                    "kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository");

    @ArchTest
    static final ArchRule bounded_contexts_have_no_cycles =
            slices().matching("kakeibo.contexts.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule identity_does_not_depend_on_ledger =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.identity..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("kakeibo.contexts.ledger..");

    @ArchTest
    static final ArchRule mufg_imports_do_not_depend_on_ledger_internals =
            noClasses()
                    .that()
                    .resideInAPackage("kakeibo.contexts.imports.mufg..")
                    .should()
                    .dependOnClassesThat()
                    .haveFullyQualifiedName("kakeibo.contexts.ledger.account.domain.AccountRepository")
                    .orShould()
                    .dependOnClassesThat()
                    .haveFullyQualifiedName("kakeibo.contexts.ledger.account.domain.WalletAccount")
                    .orShould()
                    .dependOnClassesThat()
                    .haveFullyQualifiedName("kakeibo.contexts.ledger.category.domain.CategoryRepository")
                    .orShould()
                    .dependOnClassesThat()
                    .haveFullyQualifiedName("kakeibo.contexts.ledger.category.domain.Category")
                    .orShould()
                    .dependOnClassesThat()
                    .haveFullyQualifiedName(
                            "kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository")
                    .orShould()
                    .dependOnClassesThat()
                    .haveFullyQualifiedName(
                            "kakeibo.contexts.ledger.transaction.application.TransactionCommandService");

    @ArchTest
    static final ArchRule contexts_depend_on_other_contexts_only_through_declared_public_contracts =
            classes()
                    .that()
                    .resideInAPackage("kakeibo.contexts..")
                    .should(onlyDependOnDeclaredCrossContextContracts());

    @ArchTest
    static final ArchRule category_does_not_depend_on_transaction_persistence =
            noClasses()
                    .that()
                    .resideInAnyPackage("kakeibo.contexts.ledger.category..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAnyPackage("kakeibo.contexts.ledger.transaction.infrastructure.persistence..");

    private static ArchCondition<JavaClass> onlyDependOnDeclaredCrossContextContracts() {
        return new ArchCondition<>("only depend on declared public cross-context contracts") {
            @Override
            public void check(JavaClass sourceClass, ConditionEvents events) {
                String sourceContext = extractBoundedContext(sourceClass.getPackageName());
                if (sourceContext == null) {
                    return;
                }
                for (Dependency dependency : sourceClass.getDirectDependenciesFromSelf()) {
                    JavaClass targetClass = dependency.getTargetClass();
                    String targetContext = extractBoundedContext(targetClass.getPackageName());
                    if (targetContext == null || targetContext.equals(sourceContext)) {
                        continue;
                    }
                    if (!isAllowedCrossContextTarget(sourceClass, targetClass, targetContext)) {
                        events.add(
                                SimpleConditionEvent.violated(
                                        sourceClass,
                                        "Cross-context dependency outside declared public contracts: "
                                                + dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static boolean isAllowedCrossContextTarget(
            JavaClass sourceClass, JavaClass targetClass, String targetContext) {
        String targetName = targetClass.getName();
        if (TRANSACTION_REVIEW_DECISION.equals(targetName)) {
            return true;
        }
        String topLevelTarget = stripNestedClassSuffix(targetName);
        if (PUBLIC_CONTEXT_CONTRACTS.getOrDefault(targetContext, Set.of()).contains(topLevelTarget)) {
            return true;
        }
        String topLevelSource = stripNestedClassSuffix(sourceClass.getName());
        return BACKUP_LEDGER_PERSISTENCE_BRIDGES.contains(topLevelSource)
                && BACKUP_ALLOWED_LEDGER_PERSISTENCE_TARGETS.contains(topLevelTarget);
    }

    private static String extractBoundedContext(String packageName) {
        if (!packageName.startsWith(CONTEXTS_PREFIX)) {
            return null;
        }
        String remainder = packageName.substring(CONTEXTS_PREFIX.length());
        int dotIndex = remainder.indexOf('.');
        return dotIndex < 0 ? remainder : remainder.substring(0, dotIndex);
    }

    private static String stripNestedClassSuffix(String className) {
        int nestedDelimiter = className.indexOf('$');
        return nestedDelimiter < 0 ? className : className.substring(0, nestedDelimiter);
    }
}
