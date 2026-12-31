package com.jeib.ui;

import static com.jeib.i18n.Messages.t;

import com.jeib.model.BudgetPlan;
import com.jeib.service.BudgetPlanService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;

public final class BudgetPlansViewModel {

    final ObservableList<BudgetPlan> plans = FXCollections.observableArrayList();
    final ObjectProperty<BudgetPlan> selected = new SimpleObjectProperty<>();
    final ObjectProperty<BudgetPlanService.Summary> summary = new SimpleObjectProperty<>();
    final ObjectProperty<String> error = new SimpleObjectProperty<>("");
    final ReadOnlyBooleanWrapper listLoaded = new ReadOnlyBooleanWrapper();
    private final BudgetPlanService service;
    private final Clock clock;
    private String selectedPlanId;
    private boolean applyingPlans;
    private Task<List<BudgetPlan>> pendingList;
    private Task<BudgetPlanService.Summary> pending;

    public BudgetPlansViewModel(BudgetPlanService service, Clock clock) {
        this(service, clock, null);
    }

    public BudgetPlansViewModel(BudgetPlanService service, Clock clock, String selectedPlanId) {
        this.service = service;
        this.clock = clock;
        this.selectedPlanId = selectedPlanId;
        selected.addListener((obs, before, after) -> {
            if (!applyingPlans) {
                if (after != null) {
                    this.selectedPlanId = after.id();
                }
                summary.set(null);
                loadSummary();
            }
        });
    }

    public String selectedPlanId() {
        return selectedPlanId;
    }

    Task<Void> changeAmount(BudgetPlan plan, String amount) {
        return new Task<>() {
            @Override
            protected Void call() throws Exception {
                service.changeAmount(plan, amount);
                return null;
            }
        };
    }

    public void reload() {
        if (pendingList != null) {
            pendingList.cancel();
        }
        Task<List<BudgetPlan>> task = new Task<>() {
            @Override
            protected List<BudgetPlan> call() throws Exception {
                return service.list();
            }
        };
        task.setOnSucceeded(event -> {
            if (pendingList == task) {
                pendingList = null;
                applyPlans(task.getValue());
            }
        });
        task.setOnFailed(event -> {
            if (pendingList == task) {
                pendingList = null;
                error.set(t("Something went wrong: {0}", task.getException().getMessage()));
            }
        });
        pendingList = task;
        Thread.ofVirtual().start(task);
    }

    public void selectCreatedPlan(BudgetPlan plan) {
        selected.set(plan);
    }

    private void applyPlans(List<BudgetPlan> updated) {
        var before = selected.get();
        var after = choosePlan(updated, selectedPlanId, LocalDate.now(clock));
        applyingPlans = true;
        try {
            // Both pickers may change their value while their items are replaced.
            if (!plans.equals(updated)) {
                plans.setAll(updated);
            }
            selected.set(after);
        } finally {
            applyingPlans = false;
        }
        selectedPlanId = after == null ? null : after.id();
        if (!Objects.equals(before, after)) {
            summary.set(null);
        }
        loadSummary();
        listLoaded.set(true);
    }

    static BudgetPlan choosePlan(List<BudgetPlan> plans, String selectedId, LocalDate today) {
        Comparator<BudgetPlan> byStart = Comparator.comparing(plan -> plan.dates().start());
        Comparator<BudgetPlan> byEnd = Comparator.comparing(plan -> plan.dates().end());
        return plans.stream().filter(plan -> plan.id().equals(selectedId)).findFirst()
                .or(() -> plans.stream().filter(plan -> !today.isBefore(plan.dates().start())
                        && !today.isAfter(plan.dates().end())).max(byStart))
                .or(() -> plans.stream().filter(plan -> today.isAfter(plan.dates().end()))
                        .max(byEnd.thenComparing(byStart)))
                .or(() -> plans.stream().min(byStart))
                .orElse(null);
    }

    private void loadSummary() {
        BudgetPlan plan = selected.get();
        if (pending != null) {
            pending.cancel();
            pending = null;
        }
        error.set("");
        if (plan == null) {
            return;
        }
        var task = new Task<BudgetPlanService.Summary>() {
            @Override
            protected BudgetPlanService.Summary call() throws Exception {
                return service.summarize(plan, LocalDate.now(clock));
            }
        };
        pending = task;
        task.setOnSucceeded(event -> {
            if (pending == task) {
                pending = null;
                summary.set(task.getValue());
            }
        });
        task.setOnFailed(event -> {
            if (pending == task) {
                pending = null;
                error.set(t("Something went wrong: {0}", task.getException().getMessage()));
            }
        });
        Thread.ofVirtual().start(task);
    }
}
