package kakeibo.contexts.imports.mufg.infrastructure.csv;

import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.contexts.imports.mufg.domain.MufgSourceNormalizer;
import org.junit.jupiter.api.Test;

class MufgConfigurationTest {

    @Test
    void exposesMufgSourceNormalizerBean() {
        MufgConfiguration configuration = new MufgConfiguration();
        MufgSourceNormalizer normalizer = configuration.mufgSourceNormalizer();

        assertThat(normalizer).isNotNull();
    }
}
