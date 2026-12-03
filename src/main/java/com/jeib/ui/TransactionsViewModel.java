package com.jeib.ui;

import static com.jeib.i18n.Messages.t;

import com.jeib.model.BudgetPlan;
import com.jeib.model.Category;
import com.jeib.model.DateRange;
import com.jeib.service.CategoryService;
import com.jeib.service.TransactionCommands;
import com.jeib.service.TransactionService;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;

/**
 * State for the Transactions page: the selected period's transactions, newest first. Reloads by
 * itself when the period changes or when the database becomes ready. The Dashboard can narrow
 * the list to a budget plan's expenses and optionally to one category.
 */
public final class TransactionsViewModel {

    /** "November 2026", in the app's language. */
    private static DateTimeFormatter month() {
        return DateTimeFormatter.ofPattern("LLLL yyyy", com.jeib.i18n.Messages.locale());
    }

    private final TransactionService transactions;
    private final TransactionCommands commands;
    private final Runnable afterChange;
    private final CategoryService categories;
    private final ReadOnlyObjectProperty<YearMonth> month;
    private final ReadOnlyObjectProperty<DateRange> customRange;
    private Task<List<TransactionRow>> loadTask;

    record Filter(BudgetPlan plan, Category category) { }

    private final ObservableList<TransactionRow> rows = FXCollections.observableArrayList();
    private final BooleanProperty loading = new SimpleBooleanProperty(false);
    private final StringProperty message = new SimpleStringProperty("");
    private final StringProperty summary = new SimpleStringProperty("");
    private final ObjectProperty<Filter> filter = new SimpleObjectProperty<>();

    /**
     * @param month the month chosen in the top bar (shared with the other pages)
     * @param customRange the optional start and end date chosen in the top bar
     * @param ready true once the database is migrated; nothing loads before that
     */
    public TransactionsViewModel(TransactionService transactions, TransactionCommands commands,
                                 CategoryService categories,
                                 ReadOnlyObjectProperty<YearMonth> month, ReadOnlyObjectProperty<DateRange> customRange,
                                 ReadOnlyBooleanProperty ready,
                                 Runnable afterChange) {
        this.transactions = transactions;
        this.commands = commands;
        this.afterChange = afterChange;
        this.categories = categories;
        this.month = month;
        this.customRange = customRange;
        month.addListener((obs, oldMonth, newMonth) -> {
            Filter current = filter.get();
            if (ready.get() && customRange.get() == null && (current == null || current.plan() == null)) {
                periodChanged();
            }
        });
        customRange.addListener((obs, old, range) -> {
            if (ready.get()) {
                Filter current = filter.get();
                if (current != null && current.plan() != null) {
                    filter.set(null);
                }
                periodChanged();
            }
        });
        ready.addListener((obs, wasReady, isReady) -> {
            if (isReady) {
                load();
            }
        });
    }

    /** Shows only {@code category}'s transactions, or all of them for null. */
    public void filterBy(Category category) {
        applyFilter(category == null ? null : new Filter(null, category));
    }

    void filterByPlan(BudgetPlan plan, Category category) {
        applyFilter(new Filter(Objects.requireNonNull(plan), category));
    }

    private void applyFilter(Filter next) {
        if (Objects.equals(filter.get(), next)) {
            return;
        }
        filter.set(next);
        periodChanged();
    }

    private void periodChanged() {
        rows.clear();
        summary.set("");
        message.set("");
        load();
    }

    /** Loads the selected period in the background. */
    public void load() {
        YearMonth requestedMonth = month.get();
        Filter scope = filter.get();
        BudgetPlan plan = scope == null ? null : scope.plan();
        Category only = scope == null ? null : scope.category();
        DateRange requestedRange = plan == null ? customRange.get() : plan.dates();
        DateRange dates = requestedRange == null ? DateRange.ofMonth(requestedMonth) : requestedRange;
        Task<List<TransactionRow>> task = new Task<>() {
            @Override
            protected List<TransactionRow> call() throws Exception {
                var list = plan == null ? transactions.listRange(dates) : transactions.listPlanExpenses(plan);
                if (only != null) {
                    list = list.stream().filter(t -> t.categoryId().equals(only.id())).toList();
                }
                return TransactionRow.from(list, categories.list());
            }
        };
        task.setOnSucceeded(event -> {
            // Only the latest load can update the page, even if the user switches away and back.
            if (task != loadTask) {
                return;
            }
            rows.setAll(task.getValue());
            int count = rows.size();
            String period = requestedRange == null ? month().format(requestedMonth)
                    : com.jeib.i18n.Messages.dateRange(requestedRange);
            if (only == null) {
                summary.set(count == 0 ? "" : count == 1 ? t("1 transaction") : t("{0} transactions", count));
                message.set(count == 0 ? t("No transactions in {0}.", period) : "");
            } else {
                summary.set(count == 0 ? "" : count == 1 ? t("1 transaction in {0}", only.name())
                        : t("{0} transactions in {1}", count, only.name()));
                message.set(count == 0 ? t("No {0} transactions in {1}.", only.name(), period) : "");
            }
            loading.set(false);
        });
        task.setOnFailed(event -> {
            if (task != loadTask) {
                return;
            }
            rows.clear();
            summary.set("");
            message.set(t("Couldn't load transactions: {0}", task.getException().getMessage()));
            loading.set(false);
        });
        loadTask = task;
        loading.set(true);
        Thread.ofVirtual().name("jeib-transactions").start(task);
    }

    /** Deletes (undoably) in the background, reloads, then runs {@code onDeleted} (JavaFX thread). */
    public void delete(String id, Runnable onDeleted) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                commands.delete(id);
                return null;
            }
        };
        task.setOnSucceeded(event -> {
            afterChange.run(); // reloads this list too
            onDeleted.run();
        });
        task.setOnFailed(event -> {
            message.set(t("Couldn't delete: {0}", task.getException().getMessage()));
            load();
        });
        Thread.ofVirtual().name("jeib-delete").start(task);
    }

    public ObservableList<TransactionRow> rows() {
        return rows;
    }

    /** The plan and/or category the list is narrowed to, or null for all. */
    ReadOnlyObjectProperty<Filter> filterProperty() {
        return filter;
    }

    public ReadOnlyBooleanProperty loadingProperty() {
        return loading;
    }

    /** Shown instead of the list: the empty-month text or an error; empty when there are rows. */
    public ReadOnlyStringProperty messageProperty() {
        return message;
    }

    /** "12 transactions" */
    public ReadOnlyStringProperty summaryProperty() {
        return summary;
    }
}
