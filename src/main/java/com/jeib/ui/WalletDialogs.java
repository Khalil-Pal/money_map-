package com.jeib.ui;

import static com.jeib.i18n.Messages.t;

import com.jeib.model.IncomeAllocation;
import com.jeib.model.IncomeAllocation.Target;
import com.jeib.model.SupportedCurrency;
import com.jeib.model.Transaction;
import com.jeib.service.ValidationException;
import java.math.BigDecimal;
import java.util.Objects;
import javafx.concurrent.Task;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/** Both quick entry and the full form offer this step after income is safely recorded. */
public final class WalletDialogs {
    private final DialogHost host;
    private final WalletViewModel model;
    private final Runnable changed;

    public WalletDialogs(DialogHost host, WalletViewModel model, Runnable changed) {
        this.host = host;
        this.model = model;
        this.changed = changed;
    }

    private static Label label(String text, String style) {
        var label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add(style);
        return label;
    }

    private final class Form {
        final Label error = label("", "field-error");
        final TextField amount = new TextField();
        final Button save = new Button(t("Save"));
        final Button cancel = new Button(t("Cancel"));
        final VBox box = new VBox(10);
        final Runnable finish;

        Form(String title, Runnable onClose) {
            finish = () -> { host.close(); onClose.run(); };
            box.getStyleClass().add("dialog");
            box.getChildren().add(label(title, "dialog-title"));
            box.setMaxSize(470, Region.USE_PREF_SIZE);
            save.getStyleClass().add("button-primary");
            save.setDefaultButton(true);
            cancel.getStyleClass().add("button-secondary");
            cancel.setCancelButton(true);
            cancel.setOnAction(event -> finish.run());
            error.managedProperty().bind(error.textProperty().isNotEmpty());
            error.visibleProperty().bind(error.managedProperty());
            amount.setAccessibleText(title);
        }

        void show() {
            box.getChildren().addAll(error, new HBox(10, save, cancel));
            host.show(box);
        }

        void submit(Task<?> task) {
            box.setDisable(true);
            task.setOnFailed(event -> {
                box.setDisable(false);
                error.setText(task.getException() instanceof ValidationException ? task.getException().getMessage()
                        : t("Check the amount and exchange rates."));
            });
            task.setOnSucceeded(event -> {
                finish.run();
                changed.run();
            });
            Thread.ofVirtual().start(task);
        }
    }

    void editOpening() {
        var snapshot = model.balance;
        if (snapshot == null || host.isOpen()) return;
        var form = new Form(t("Starting balance"), () -> {});
        form.amount.setId("editOpening");
        form.amount.setText(BigDecimal.valueOf(snapshot.opening(), 2).toPlainString());
        form.box.getChildren().addAll(label(t("Enter the amount you had before your first transaction."), "muted"),
                new HBox(10, form.amount, new Label(snapshot.openingCurrency().name())));
        form.save.setOnAction(event -> form.submit(model.changeOpening(form.amount.getText(), snapshot.openingCurrency())));
        form.show();
        form.amount.requestFocus();
        form.amount.selectAll();
    }

    public void offer(Transaction income, Runnable onClose) {
        if (!model.received(income) || host.isOpen()) {
            onClose.run();
            return;
        }
        var previous = income.allocation();
        var form = new Form(t("Allocate income"), onClose);
        var unit = SupportedCurrency.valueOf(income.currency());
        var picker = new ComboBox<Target>();
        picker.setId("allocationTarget");
        picker.setMaxWidth(Double.MAX_VALUE);
        picker.setPromptText(t("Choose a budget or savings goal"));
        picker.setAccessibleText(picker.getPromptText());
        picker.setConverter(new StringConverter<>() {
            @Override public String toString(Target target) {
                if (target == null) return "";
                return (target.goal() ? t("Savings goals") : t("Budget plan")) + " · " + target.name()
                        + " · " + target.currency().name();
            }
            @Override public Target fromString(String value) { return null; }
        });
        form.amount.setId("allocationAmount");
        form.amount.setText(BigDecimal.valueOf(previous == null ? income.amountMinor() : previous.amount(), 2).toPlainString());
        var preview = label("", "muted");
        form.box.getChildren().addAll(label(t("Income") + "   " + unit.format(income.amountMinor()), "card-title"),
                picker, new HBox(10, form.amount, new Label(unit.name())), preview);
        if (previous != null) {
            var remove = new Button(t("Remove allocation"));
            remove.getStyleClass().add("button-link");
            remove.setOnAction(event -> form.submit(model.allocate(income, null)));
            form.box.getChildren().add(remove);
        } else {
            form.cancel.setText(t("Done"));
        }
        form.save.setDisable(true);
        form.save.setText(t("Allocate"));
        form.save.setId("saveAllocation");
        var task = model.destinations();
        task.setOnSucceeded(event -> {
            var options = task.getValue();
            picker.getItems().setAll(options.targets());
            Runnable refresh = () -> {
                form.save.setDisable(true);
                form.error.setText("");
                preview.setText("");
                var target = picker.getValue();
                if (target == null) return;
                try {
                    IncomeAllocation share = options.preview(income, target, form.amount.getText());
                    String effect = target.goal() ? t("Saved") : t("Budget limit");
                    preview.setText(effect + "   " + target.currency().format(target.current()) + " → "
                            + target.currency().format(target.base(previous) + share.credit()) + "\n"
                            + (target.goal() ? t("Savings are set aside from your available balance.")
                            : t("Changing a budget does not spend money.")));
                    form.save.setDisable(Objects.equals(share, previous));
                    form.save.setOnAction(action -> form.submit(model.allocate(income, share)));
                } catch (ValidationException e) {
                    form.error.setText(e.getMessage());
                }
            };
            picker.valueProperty().addListener((o, a, b) -> refresh.run());
            form.amount.textProperty().addListener((o, a, b) -> refresh.run());
            options.targets().stream().filter(target -> target.matches(previous)).findFirst().ifPresent(picker::setValue);
            if (options.targets().isEmpty()) preview.setText(t("Create a budget or goal first. You can allocate this income later by editing it."));
        });
        task.setOnFailed(event -> form.error.setText(t("Check the amount and exchange rates.")));
        form.show();
        Thread.ofVirtual().start(task);
    }
}
