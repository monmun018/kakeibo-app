package kakeibo.platform.observability;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import kakeibo.contexts.imports.mail.application.MailImportAccountCurrencyMismatchException;
import kakeibo.contexts.imports.mail.application.MailImportInvalidCandidateReviewException;
import kakeibo.contexts.ledger.account.application.AccountHasTransactionsException;
import kakeibo.contexts.ledger.account.domain.AccountCurrencyCannotChangeException;
import kakeibo.contexts.ledger.category.application.CategoryHasTransactionsException;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.dao.DataIntegrityViolationException;

class MutationMetricsAspectTest {

    @Test
    void recordsSuccessCounterAndDuration() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SampleMutationApi proxy = proxied(registry);

        assertThat(proxy.success()).isEqualTo("ok");

        assertThat(
                        registry
                                .get("kakeibo_mutation_total")
                                .tag("action", "sample.success")
                                .tag("result", "success")
                                .tag("error_code", "NONE")
                                .counter()
                                .count())
                .isEqualTo(1.0);
        assertThat(
                        registry
                                .get("kakeibo_mutation_duration_seconds")
                                .tag("action", "sample.success")
                                .tag("result", "success")
                                .timer()
                                .count())
                .isEqualTo(1L);
    }

    @Test
    void recordsErrorCounterAndDuration() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SampleMutationApi proxy = proxied(registry);

        assertThatThrownBy(proxy::notFound).isInstanceOf(NotFoundException.class);

        assertThat(
                        registry
                                .get("kakeibo_mutation_total")
                                .tag("action", "sample.not_found")
                                .tag("result", "error")
                                .tag("error_code", "NOT_FOUND")
                                .counter()
                                .count())
                .isEqualTo(1.0);
        assertThat(
                        registry
                                .get("kakeibo_mutation_duration_seconds")
                                .tag("action", "sample.not_found")
                                .tag("result", "error")
                                .timer()
                                .count())
                .isEqualTo(1L);
    }

    @Test
    void recordsAccountHasTransactionsUsingTheHttpContractErrorCode() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SampleMutationApi proxy = proxied(registry);

        assertThatThrownBy(proxy::accountHasTransactions)
                .isInstanceOf(AccountHasTransactionsException.class);

        assertThat(
                        registry
                                .get("kakeibo_mutation_total")
                                .tag("action", "sample.account_delete")
                                .tag("result", "error")
                                .tag("error_code", "ACCOUNT_HAS_TRANSACTIONS")
                                .counter()
                                .count())
                .isEqualTo(1.0);
    }

    @Test
    void recordsCategoryHasTransactionsUsingTheHttpContractErrorCode() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SampleMutationApi proxy = proxied(registry);

        assertThatThrownBy(proxy::categoryHasTransactions)
                .isInstanceOf(
                        CategoryHasTransactionsException.class);

        assertThat(
                        registry
                                .get("kakeibo_mutation_total")
                                .tag("action", "sample.category_delete")
                                .tag("result", "error")
                                .tag("error_code", "CATEGORY_HAS_TRANSACTIONS")
                                .counter()
                                .count())
                .isEqualTo(1.0);
    }

    @Test
    void recordsDataIntegrityViolationUsingTheHttpContractErrorCode() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SampleMutationApi proxy = proxied(registry);

        assertThatThrownBy(proxy::dataIntegrityViolation)
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(
                        registry
                                .get("kakeibo_mutation_total")
                                .tag("action", "sample.data_conflict")
                                .tag("result", "error")
                                .tag("error_code", "DATA_CONFLICT")
                                .counter()
                                .count())
                .isEqualTo(1.0);
    }

    @Test
    void recordsAccountCurrencyCannotChangeUsingTheHttpContractErrorCode() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SampleMutationApi proxy = proxied(registry);

        assertThatThrownBy(proxy::accountCurrencyCannotChange)
                .isInstanceOf(
                        AccountCurrencyCannotChangeException.class);

        assertThat(
                        registry
                                .get("kakeibo_mutation_total")
                                .tag("action", "sample.account_update")
                                .tag("result", "error")
                                .tag("error_code", "ACCOUNT_CURRENCY_CANNOT_CHANGE")
                                .counter()
                                .count())
                .isEqualTo(1.0);
    }

    @Test
    void recordsMailCurrencyMismatchUsingTheHttpContractErrorCode() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SampleMutationApi proxy = proxied(registry);

        assertThatThrownBy(proxy::mailCurrencyMismatch)
                .isInstanceOf(MailImportAccountCurrencyMismatchException.class);

        assertThat(
                        registry
                                .get("kakeibo_mutation_total")
                                .tag("action", "sample.mail_currency")
                                .tag("result", "error")
                                .tag("error_code", "MAIL_IMPORT_ACCOUNT_CURRENCY_MISMATCH")
                                .counter()
                                .count())
                .isEqualTo(1.0);
    }

    @Test
    void recordsInvalidMailReviewUsingTheHttpContractErrorCode() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SampleMutationApi proxy = proxied(registry);

        assertThatThrownBy(proxy::invalidMailReview)
                .isInstanceOf(MailImportInvalidCandidateReviewException.class);

        assertThat(
                        registry
                                .get("kakeibo_mutation_total")
                                .tag("action", "sample.mail_review")
                                .tag("result", "error")
                                .tag("error_code", "MAIL_IMPORT_INVALID_CANDIDATE_REVIEW")
                                .counter()
                                .count())
                .isEqualTo(1.0);
    }

    private SampleMutationApi proxied(SimpleMeterRegistry registry) {
        SampleMutationApi target = new SampleMutationApi();
        AspectJProxyFactory proxyFactory = new AspectJProxyFactory(target);
        proxyFactory.addAspect(new MutationMetricsAspect(registry));
        return proxyFactory.getProxy();
    }

    static class SampleMutationApi {

        @MutationAction("sample.success")
        public String success() {
            return "ok";
        }

        @MutationAction("sample.not_found")
        public String notFound() {
            throw new NotFoundException("Missing");
        }

        @MutationAction("sample.account_delete")
        public String accountHasTransactions() {
            throw new AccountHasTransactionsException();
        }

        @MutationAction("sample.category_delete")
        public String categoryHasTransactions() {
            throw new CategoryHasTransactionsException();
        }

        @MutationAction("sample.data_conflict")
        public String dataIntegrityViolation() {
            throw new DataIntegrityViolationException("foreign key violation");
        }

        @MutationAction("sample.account_update")
        public String accountCurrencyCannotChange() {
            throw new AccountCurrencyCannotChangeException();
        }

        @MutationAction("sample.mail_currency")
        public String mailCurrencyMismatch() {
            throw new MailImportAccountCurrencyMismatchException(
                    new IllegalArgumentException("implementation detail"));
        }

        @MutationAction("sample.mail_review")
        public String invalidMailReview() {
            throw new MailImportInvalidCandidateReviewException(
                    new IllegalArgumentException("implementation detail"));
        }
    }
}
