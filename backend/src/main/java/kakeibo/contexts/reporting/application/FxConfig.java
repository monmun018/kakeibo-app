package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties bound under {@code kakeibo.fx}, defining the base currency and static
 * exchange rates expressed as base-currency units per one unit of each currency.
 */
@Component
@ConfigurationProperties(prefix = "kakeibo.fx")
public class FxConfig {

    /** Base currency that all rates are expressed in. */
    private String base = "VND";

    /** Rate per 1 unit of currency, expressed in the base currency. */
    private Map<String, BigDecimal> rates = new LinkedHashMap<>();

    public String getBase() {
        return base;
    }

    public void setBase(String base) {
        this.base = base;
    }

    public Map<String, BigDecimal> getRates() {
        return rates;
    }

    public void setRates(Map<String, BigDecimal> rates) {
        this.rates = rates;
    }
}
