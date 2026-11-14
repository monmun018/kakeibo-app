package kakeibo.contexts.imports.mufg.application;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.rules.application.BankImportRuleService;
import kakeibo.contexts.imports.rules.domain.BankImportRule;
import kakeibo.contexts.imports.rules.domain.BankImportRuleTemplate;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import org.springframework.stereotype.Service;

/**
 * Queries MUFG-eligible accounts, active user import rules, and provider templates required to
 * initialize the MUFG CSV import screen.
 */
@Service
public class MufgSetupQueryService {

    static final short MUFG_PROVIDER_CODE = 101;

    private final AccountQueryService accountQueries;
    private final BankImportRuleService ruleService;

    /** Creates the MUFG setup query service backed by account and rule read boundaries. */
    public MufgSetupQueryService(
            AccountQueryService accountQueries, BankImportRuleService ruleService) {
        this.accountQueries = accountQueries;
        this.ruleService = ruleService;
    }

    /**
     * Returns MUFG-eligible accounts ({@link AccountProvider#MUFG}), user import rules, provider
     * templates, and a {@code ready} flag indicating at least one eligible account exists.
     */
    public MufgSetupInfo getSetupInfo(UUID userId) {
        // Step 1: Load user accounts and filter to MUFG provider
        List<AccountResult> allAccounts = accountQueries.listByUser(new ListAccountsQuery(userId));
        List<AccountResult> eligible =
                allAccounts.stream().filter(a -> a.provider() == AccountProvider.MUFG).toList();

        // Step 2: Load user MUFG import rules and built-in MUFG rule templates
        List<BankImportRule> rules = ruleService.listRules(userId, MUFG_PROVIDER_CODE);
        List<BankImportRuleTemplate> templates = ruleService.listTemplates(MUFG_PROVIDER_CODE);

        return new MufgSetupInfo(eligible, rules, templates, !eligible.isEmpty());
    }

    /** Carries MUFG setup accounts, active import rules, rule templates, and readiness state. */
    public record MufgSetupInfo(
            List<AccountResult> eligibleAccounts,
            List<BankImportRule> availableRules,
            List<BankImportRuleTemplate> availableTemplates,
            boolean ready) {}
}
