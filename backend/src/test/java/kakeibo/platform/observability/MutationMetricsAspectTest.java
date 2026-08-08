package kakeibo.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import kakeibo.contexts.ledger.account.application.AccountHasTransactionsException;
import kakeibo.sharedkernel.application.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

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
  }
}
