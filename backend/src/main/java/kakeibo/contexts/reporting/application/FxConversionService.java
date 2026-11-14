package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Converts monetary amounts between currencies using a config-driven rate table.
 *
 * <p>Rates are defined relative to a single base currency in {@link FxConfig}. The table is
 * expected to contain rates expressed as "how many base-currency units equal 1 unit of the listed
 * currency" — for example, if base is VND then {@code USD: 25000} means 1 USD = 25 000 VND.
 */
@Service
public class FxConversionService {

    private final FxConfig config;

    public FxConversionService(FxConfig config) {
        this.config = config;
    }

    public String baseCurrency() {
        return normalize(config.getBase());
    }

    public BigDecimal convert(BigDecimal amount, String fromCurrency, String toCurrency) {
        if (amount == null) return BigDecimal.ZERO;
        String from = normalize(fromCurrency);
        String to = normalize(toCurrency);
        if (from.equals(to)) return amount;

        Map<String, BigDecimal> rates = normalizeRates(config.getRates());
        String base = baseCurrency();

        BigDecimal amountInBase =
                from.equals(base) ? amount : amount.multiply(requireRate(rates, from));

        if (to.equals(base)) return amountInBase;
        BigDecimal toRate = requireRate(rates, to);
        if (toRate.signum() == 0) {
            throw new IllegalStateException("FX rate for '" + to + "' cannot be zero");
        }
        return amountInBase.divide(toRate, 6, RoundingMode.HALF_UP);
    }

    public BigDecimal convertToBase(BigDecimal amount, String fromCurrency) {
        return convert(amount, fromCurrency, baseCurrency());
    }

    private BigDecimal requireRate(Map<String, BigDecimal> rates, String currency) {
        BigDecimal rate = rates.get(currency);
        if (rate == null) {
            throw new IllegalStateException(
                    "FX rate missing for currency '"
                            + currency
                            + "'. Configure kakeibo.fx.rates in application.yml.");
        }
        return rate;
    }

    private Map<String, BigDecimal> normalizeRates(Map<String, BigDecimal> rates) {
        Map<String, BigDecimal> normalized = new HashMap<>();
        for (Map.Entry<String, BigDecimal> entry : rates.entrySet()) {
            normalized.put(
                    normalize(entry.getKey()), Objects.requireNonNullElse(entry.getValue(), BigDecimal.ZERO));
        }
        return normalized;
    }

    private String normalize(String currency) {
        return currency == null ? "" : currency.trim().toUpperCase();
    }
}
