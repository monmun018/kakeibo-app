package kakeibo.contexts.ledger.finance;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

import java.time.*;
import java.util.*;
import kakeibo.contexts.ledger.finance.application.*;
import kakeibo.contexts.ledger.finance.domain.FinanceBook;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class FinanceTimezoneTest {
  @Test
  void japaneseBusinessDateDoesNotRejectTheFirstNineHoursOfTheDay() {
    var repo = mock(FinanceRepository.class);
    UUID user = UUID.randomUUID();
    when(repo.load(user, false))
        .thenReturn(new FinanceRepository.BookState(0, FinanceBook.empty()));
    when(repo.facts(user)).thenReturn(List.of());
    var accounts = mock(kakeibo.contexts.ledger.account.domain.AccountRepository.class);
    when(accounts.findByUserId(user)).thenReturn(List.of());
    var json = new ObjectMapper();
    var service =
        new FinanceService(
            repo,
            accounts,
            null,
            null,
            null,
            null,
            null,
            json,
            Clock.fixed(Instant.parse("2026-10-26T16:00:00Z"), ZoneOffset.UTC),
            null);
    var command =
        json.readValue(
            "{\"commandKey\":\"date\",\"expectedVersion\":0,\"date\":\"2026-10-27\",\"amount\":1000,\"currency\":\"JPY\",\"counterparty\":\"Friend\",\"direction\":\"borrow\",\"openingOnly\":true}",
            FinanceCommand.class);
    assertThatCode(() -> service.preview(user, "create_loan", command)).doesNotThrowAnyException();
  }
}
