package com.jeib.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** One part of a single income. The rest stays unassigned. */
public record IncomeAllocation(String planId, String goalId, long amount, long credit) {
    public static final long MAX = 99_999_999_999L;

    public IncomeAllocation {
        if ((planId == null) == (goalId == null) || amount <= 0 || credit <= 0 || amount > MAX || credit > MAX) {
            throw new IllegalArgumentException("Invalid income allocation");
        }
    }

    public String targetId() {
        return planId != null ? planId : goalId;
    }

    public record Target(String id, String name, boolean goal, SupportedCurrency currency, long current) {
        public boolean matches(IncomeAllocation allocation) {
            return allocation != null && id.equals(goal ? allocation.goalId() : allocation.planId());
        }

        public long base(IncomeAllocation previous) {
            return matches(previous) ? current - previous.credit() : current;
        }
    }

    /** Round only the final cross-currency amount. A note edit preserves the original credit. */
    public static IncomeAllocation assign(long income, SupportedCurrency from, long portion,
                                          Target target, ExchangeRates rates, IncomeAllocation previous) {
        Objects.requireNonNull(target);
        if (portion <= 0 || portion > income) throw new IllegalArgumentException("Invalid portion");
        if (target.matches(previous) && portion == previous.amount()) return previous;
        long converted = from == target.currency() ? portion : BigDecimal.valueOf(portion)
                .multiply(rates.rate(from).orElseThrow(() -> new IllegalArgumentException("Missing rate")))
                .divide(rates.rate(target.currency()).orElseThrow(() -> new IllegalArgumentException("Missing rate")),
                        0, RoundingMode.HALF_EVEN).longValueExact();
        if (converted > MAX - target.base(previous)) throw new IllegalArgumentException("Amount too large");
        return new IncomeAllocation(target.goal() ? null : target.id(), target.goal() ? target.id() : null,
                portion, converted);
    }
}
