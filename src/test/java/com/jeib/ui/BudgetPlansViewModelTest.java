package com.jeib.ui;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.jeib.model.BudgetPlan;
import com.jeib.model.DateRange;
import com.jeib.model.SupportedCurrency;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class BudgetPlansViewModelTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    @Test
    void defaultsToMostRecentActivePlanIncludingItsFirstAndLastDay() {
        var upcoming = plan("upcoming", 1, 7);
        var ongoing = plan("ongoing", -10, 10);
        var oneDayPlan = plan("one-day", 0, 0);

        assertSame(oneDayPlan, BudgetPlansViewModel.choosePlan(List.of(upcoming, ongoing, oneDayPlan), null, TODAY));
    }

    @Test
    void preservesAChosenPlanByIdEvenWhenItsDetailsChange() {
        var current = plan("current", -1, 5);
        var refreshedPrevious = plan("previous", -7, -1);

        assertSame(refreshedPrevious, BudgetPlansViewModel.choosePlan(List.of(current, refreshedPrevious),
                "previous", TODAY));
    }

    @Test
    void fallsBackToLatestCompletedPlanWhenASelectionDisappearsAndNoneIsActive() {
        var older = plan("older", -7, -2);
        var lastCompleted = plan("last-completed", -9, -1);
        var upcoming = plan("upcoming", 1, 7);

        assertSame(lastCompleted, BudgetPlansViewModel.choosePlan(List.of(upcoming, older, lastCompleted),
                "deleted", TODAY));
    }

    @Test
    void usesTheNearestUpcomingPlanIfNoPlanHasStarted() {
        var later = plan("later", 7, 9);
        var next = plan("next", 3, 5);

        assertSame(next, BudgetPlansViewModel.choosePlan(List.of(later, next), null, TODAY));
        assertNull(BudgetPlansViewModel.choosePlan(List.of(), null, TODAY));
    }

    private static BudgetPlan plan(String id, int startOffset, int endOffset) {
        return new BudgetPlan(id, id, new DateRange(TODAY.plusDays(startOffset), TODAY.plusDays(endOffset)),
                10_000, SupportedCurrency.USD, Set.of("food"));
    }
}
