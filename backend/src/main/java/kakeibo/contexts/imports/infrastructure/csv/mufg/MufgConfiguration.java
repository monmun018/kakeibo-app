package kakeibo.contexts.imports.infrastructure.csv.mufg;

import kakeibo.contexts.imports.domain.mufg.MufgSourceNormalizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Spring infrastructure configuration for MUFG bank statement import components. */
@Configuration
public class MufgConfiguration {

    /**
     * Exposes {@link MufgSourceNormalizer} as a Spring bean for dependency injection.
     *
     * @return a canonical normalizer instance
     */
    @Bean
    @ConditionalOnMissingBean
    public MufgSourceNormalizer mufgSourceNormalizer() {
        return new MufgSourceNormalizer();
    }
}
