package com.jeib.ui;

import static com.jeib.i18n.Messages.t;

import com.jeib.i18n.Messages;
import com.jeib.model.BudgetPlan;
import com.jeib.model.Category;
import com.jeib.model.DateRange;
import com.jeib.model.SupportedCurrency;
import com.jeib.model.Transaction;
import com.jeib.model.TransactionType;
import com.jeib.service.AppInfo;
import com.jeib.service.BudgetService.LimitLine;
import com.jeib.service.BudgetPlanService;
import com.jeib.service.CategoryService;
import com.jeib.service.CrashLog;
import com.jeib.service.CurrencyService;
import com.jeib.service.ProblemReport;
import com.jeib.service.TransactionHistoryReset;
import java.io.IOException;
import java.math.BigDecimal;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.beans.value.ObservableValue;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Region;

/**
 * Opens the app's dialogs in the {@link DialogHost}. Each opening gets a fresh view-model, so no
 * state leaks from one dialog to the next. Only one dialog is open at a time.
 */
public final class Dialogs {

    private final DialogHost host;
    private final WalletDialogs walletDialogs;
    private final Supplier<SetupViewModel> setupViewModels;
    private final Supplier<TransactionDialogViewModel> transactionViewModels;
    private final BiFunction<LimitLine, SupportedCurrency, LimitDialogViewModel> limitViewModels;
    private final BiFunction<Category, TransactionType, CategoryDialogViewModel> categoryViewModels;
    private final Runnable afterChange;
    private final Toasts toasts;

    /**
     * @param afterChange           runs on the JavaFX thread after any save or delete (see DataChanged)
     */
    public Dialogs(DialogHost host, WalletDialogs walletDialogs, Supplier<SetupViewModel> setupViewModels,
                   Supplier<TransactionDialogViewModel> transactionViewModels,
                   BiFunction<LimitLine, SupportedCurrency, LimitDialogViewModel> limitViewModels,
                   BiFunction<Category, TransactionType, CategoryDialogViewModel> categoryViewModels,
                   Runnable afterChange,
                   Toasts toasts) {
        this.host = host;
        this.walletDialogs = walletDialogs;
        this.setupViewModels = setupViewModels;
        this.transactionViewModels = transactionViewModels;
        this.limitViewModels = limitViewModels;
        this.categoryViewModels = categoryViewModels;
        this.afterChange = afterChange;
        this.toasts = toasts;
    }

    /** First-launch setup. It can't be cancelled; {@code onDone} runs once the currency is saved. */
    public void openSetup(Runnable onDone) {
        if (host.isOpen()) {
            host.close(); // setup comes before anything else
        }
        SetupViewModel viewModel = setupViewModels.get();
        host.show(load("setup.fxml", new SetupController(viewModel, () -> {
            host.close();
            onDone.run();
        })));
    }

    public void openNewTransaction() {
        openTransaction(TransactionDialogViewModel::startNew, () -> {});
    }

    public void openDataReset(TransactionHistoryReset reset, Runnable restart) {
        if (!host.isOpen()) {
            host.show(load("danger-zone.fxml",
                    new DangerZoneController(new DangerZoneViewModel(reset), host::close, restart, toasts)));
        }
    }

    void openPlanAmount(BudgetPlansViewModel plans) {
        var plan = plans.selected.get();
        if (host.isOpen() || plan == null) return;
        var title = new Label(t("Edit budget amount"));
        title.getStyleClass().add("dialog-title");
        var name = new Label(plan.name() + " · " + plan.currency().name());
        name.setWrapText(true);
        var input = new TextField(BigDecimal.valueOf(plan.limitMinor(), 2).toPlainString());
        input.setId("budgetAmount");
        input.setAccessibleText(t("Edit budget amount"));
        var error = new Label();
        error.getStyleClass().add("field-error");
        error.setWrapText(true);
        var save = new Button(t("Save"));
        save.getStyleClass().add("button-primary");
        save.setDefaultButton(true);
        var cancel = new Button(t("Cancel"));
        cancel.getStyleClass().add("button-secondary");
        cancel.setCancelButton(true);
        cancel.setOnAction(event -> host.close());
        var buttons = new HBox(10, save, cancel);
        var dialog = new VBox(12, title, name, input, error, buttons);
        dialog.getStyleClass().add("dialog");
        dialog.setMaxSize(440, Region.USE_PREF_SIZE);
        save.setOnAction(event -> {
            var task = plans.changeAmount(plan, input.getText());
            dialog.setDisable(true);
            task.setOnFailed(failure -> {
                dialog.setDisable(false);
                error.setText(task.getException().getMessage());
            });
            task.setOnSucceeded(done -> {
                host.close();
                afterChange.run();
            });
            Thread.ofVirtual().name("jeib-budget-amount").start(task);
        });
        host.show(dialog);
        input.requestFocus();
        input.selectAll();
    }

    public void openDateRange(DateRange initial, Consumer<DateRange> onApply) {
        if (host.isOpen()) {
            return;
        }
        host.show(load("date-range-dialog.fxml", new DateRangeDialogController(initial, host::close, range -> {
            host.close();
            onApply.accept(range);
        })));
    }

    void openCalendarDay(LocalDate date, ObservableValue<List<TransactionRow>> rows,
                         ObservableValue<String> error, Button trigger) {
        if (host.isOpen()) {
            return;
        }
        var dialog = new CalendarDayDialog(date, rows, error, () -> {
            host.close();
            trigger.requestFocus();
        }, transaction -> {
            host.close();
            openTransaction(viewModel -> viewModel.startEdit(transaction),
                    () -> openCalendarDay(date, rows, error, trigger));
        });
        host.show(dialog);
        dialog.focusClose();
    }

    public void openBudgetPlan(BudgetPlanService plans, CategoryService categories, CurrencyService currencies,
                               LocalDate today, boolean firstPlan, Consumer<BudgetPlan> onSaved) {
        if (!host.isOpen()) {
            var viewModel = new BudgetPlanDialogViewModel(plans, categories, currencies);
            host.show(load("budget-plan-dialog.fxml", new BudgetPlanDialogController(
                    viewModel, today, firstPlan, host::close, afterChange, plan -> {
                        host.close();
                        onSaved.accept(plan);
                        afterChange.run();
                    })));
        }
    }

    public void openEditTransaction(Transaction transaction) {
        openTransaction(viewModel -> viewModel.startEdit(transaction), () -> {});
    }

    private void openTransaction(Consumer<TransactionDialogViewModel> prepare, Runnable onClose) {
        if (host.isOpen()) {
            return;
        }
        TransactionDialogViewModel viewModel = transactionViewModels.get();
        prepare.accept(viewModel);
        Runnable finish = () -> {
            host.close();
            afterChange.run(); // a category may have been added inline before cancellation
            onClose.run();
        };
        Runnable saved = () -> {
            host.close();
            afterChange.run();
            walletDialogs.offer(viewModel.savedEntry, onClose);
        };
        host.show(load("transaction-dialog.fxml", new TransactionDialogController(viewModel, finish, saved)));
        viewModel.load();
    }

    /** Sets, changes, or removes one limit (a category's, or the overall one). */
    public void openLimit(LimitLine line, SupportedCurrency mainCurrency) {
        if (host.isOpen()) {
            return;
        }
        LimitDialogViewModel viewModel = limitViewModels.apply(line, mainCurrency);
        host.show(load("limit-dialog.fxml", new LimitDialogController(viewModel, mainCurrency.name(),
                host::close, () -> {
                    host.close();
                    afterChange.run();
                })));
    }

    /** New category of {@code kind} (editing null), or edit / delete {@code editing}. */
    public void openCategory(Category editing, TransactionType kind) {
        if (host.isOpen()) {
            return;
        }
        CategoryDialogViewModel viewModel = categoryViewModels.apply(editing, kind);
        host.show(load("category-dialog.fxml", new CategoryDialogController(viewModel, host::close, message -> {
            host.close();
            afterChange.run();
            toasts.show(message);
        })));
        viewModel.load();
    }

    /** Opens a reviewable email draft from Settings or the crash toast. */
    public static void reportProblem(CrashLog crashLog, Toasts toasts) {
        openSupport(() -> ProblemReport.problemUrl(crashLog.lastLines(40)), toasts);
    }

    static void feedbackAndSupport(Toasts toasts) {
        Links.browse(ProblemReport.supportUrl(), () -> toasts.show(
                t("Couldn't open Gmail. Send your feedback to {0}.", Messages.ltr(AppInfo.FEEDBACK_EMAIL))));
    }

    private static void openSupport(Supplier<String> draft, Toasts toasts) {
        Links.mail(draft, () -> toasts.show(
                t("Couldn't open your email app. Send your report to {0}.", Messages.ltr(AppInfo.SUPPORT_EMAIL))));
    }

    private static Parent load(String fxml, Object controller) {
        FXMLLoader loader = new FXMLLoader(Objects.requireNonNull(Dialogs.class.getResource(fxml), fxml));
        loader.setResources(com.jeib.i18n.Messages.bundle());
        loader.setControllerFactory(type -> controller);
        try {
            return loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("Can't load " + fxml, e);
        }
    }
}
