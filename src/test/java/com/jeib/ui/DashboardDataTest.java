package com.jeib.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jeib.model.BudgetPlan;
import com.jeib.model.Category;
import com.jeib.model.DateRange;
import com.jeib.model.SupportedCurrency;
import com.jeib.model.TransactionType;
import com.jeib.service.BudgetPlanService.Summary;
import com.jeib.service.BudgetService.CategorySpending;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DashboardDataTest {

    private static final BudgetPlan PLAN = new BudgetPlan("plan", "Winter expenses",
            new DateRange(LocalDate.of(2026, 11, 12), LocalDate.of(2026, 12, 12)),
            200_000, SupportedCurrency.RUB, Set.of("food", "rent", "health", "transport"));

    private static CategorySpending spending(String id, int color, long amount) {
        return new CategorySpending(new Category(id, id, TransactionType.EXPENSE, color, false), amount);
    }

    @Test
    void showsNonzeroCategoriesByShareOfThePlanTotal() {
        var summary = new Summary(PLAN, 100_000, List.of(
                spending("food", 0, 30_000), spending("rent", 1, 60_000),
                spending("health", 2, 0), spending("transport", 3, 10_000)), Set.of(), null);

        var slices = DashboardData.slices(summary);
        assertEquals(List.of("rent", "food", "transport"), slices.stream().map(s -> s.category().id()).toList());
        assertEquals(List.of(60, 30, 10), slices.stream().map(DashboardData.Slice::percent).toList());
    }

    @Test
    void keepsSmallExpensesInTheChartEvenWhenTheirShareRoundsToZero() {
        var summary = new Summary(PLAN, 100_000, List.of(
                spending("food", 0, 99_999), spending("health", 2, 1)), Set.of(), null);

        var small = DashboardData.slices(summary).getLast();
        assertEquals("health", small.category().id());
        assertEquals(1, small.amountMinor());
        assertEquals(0, small.percent());
    }

    @Test
    void anUnspentPlanHasNoSlices() {
        var summary = new Summary(PLAN, 0, List.of(spending("food", 0, 0)), Set.of(), null);

        assertTrue(DashboardData.slices(summary).isEmpty());
    }
}
