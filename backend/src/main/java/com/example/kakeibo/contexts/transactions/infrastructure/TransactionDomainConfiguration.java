package com.example.kakeibo.contexts.transactions.infrastructure;

import com.example.kakeibo.contexts.transactions.domain.LedgerMutationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TransactionDomainConfiguration {

    @Bean
    LedgerMutationService ledgerMutationService() {
        return new LedgerMutationService();
    }
}
