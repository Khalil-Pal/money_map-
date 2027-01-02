package com.jeib.model;

import java.util.EnumMap;
import java.util.Map;

/** Cash across the full ledger through today. A budget is a spending limit, never a cash outflow. */
public final class Wallet {
    public static final String OPENING = "wallet.opening";
    public static final String UNIT = "wallet.currency";
    private final Map<SupportedCurrency, Long> net = new EnumMap<>(SupportedCurrency.class);
    private final Map<SupportedCurrency, Long> savings = new EnumMap<>(SupportedCurrency.class);

    public static long parseOpening(String raw) {
        String text = Digits.normalize(raw == null ? "" : raw).trim();
        if (text.isEmpty()) return 0;
        boolean negative = text.startsWith("-");
        long value = Money.parseMinorUnits(negative ? text.substring(1) : text);
        if (value > IncomeAllocation.MAX) throw new IllegalArgumentException("Opening balance too large");
        return negative ? -value : value;
    }

    public void add(SupportedCurrency currency, long signedMinor) {
        net.merge(currency, signedMinor, Math::addExact);
    }

    public void saved(SupportedCurrency currency, long amount) {
        savings.merge(currency, amount, Math::addExact);
    }

    public record Balance(SupportedCurrency currency, long available, long saved, long opening,
                          SupportedCurrency openingCurrency) {}

    public Balance calculate(ExchangeRates rates, long opening, SupportedCurrency unit) {
        var totals = new EnumMap<>(net);
        totals.merge(unit, opening, Math::addExact);
        long reserved = total(savings, rates);
        savings.forEach((currency, amount) -> totals.merge(currency, -amount, Math::addExact));
        return new Balance(rates.main(), total(totals, rates), reserved, opening, unit);
    }

    private static long total(Map<SupportedCurrency, Long> amounts, ExchangeRates rates) {
        long result = 0;
        for (var entry : amounts.entrySet()) {
            if (entry.getValue() != 0) {
                result = Math.addExact(result, rates.toMain(entry.getValue(), entry.getKey()));
            }
        }
        return result;
    }
}
