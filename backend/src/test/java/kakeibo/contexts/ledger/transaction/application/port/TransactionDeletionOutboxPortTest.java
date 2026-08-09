package kakeibo.contexts.ledger.transaction.application.port;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TransactionDeletionOutboxPortTest {

  @Test
  void isExposedFromTheLedgerApplicationPortPackage() {
    assertThat(TransactionDeletionOutboxPort.class.getPackageName())
        .isEqualTo("kakeibo.contexts.ledger.transaction.application.port");
  }
}
