package com.jeib.ui;

import com.jeib.model.Category;
import com.jeib.service.BudgetPlanService.Summary;
import com.jeib.service.BudgetService.CategorySpending;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

/** Spending by category for the selected plan's chart. */
final class DashboardData {

    private DashboardData() { }

    record Slice(Category category, long amountMinor, int percent) { }

    static List<Slice> slices(Summary summary) {
        if (summary.spentMinor() == 0) {
            return List.of();
        }
        BigDecimal total = BigDecimal.valueOf(summary.spentMinor());
        return summary.byCategory().stream()
                .filter(line -> line.spentMinor() > 0)
                .sorted(Comparator.comparingLong(CategorySpending::spentMinor).reversed())
                .map(line -> new Slice(line.category(), line.spentMinor(), BigDecimal.valueOf(line.spentMinor())
                        .movePointRight(2).divide(total, 0, RoundingMode.HALF_UP).intValueExact()))
                .toList();
    }
}
