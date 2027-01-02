package com.jeib.ui;

import static com.jeib.i18n.Messages.t;

import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Wires transactions.fxml to {@link TransactionsViewModel}. Holds no state of its own. */
public final class TransactionsController {

    private final TransactionsViewModel viewModel;
    private final Dialogs dialogs;

    @FXML private HBox filterBar;
    @FXML private HBox filterChip;
    @FXML private Button showAll;
    @FXML private Label summary;
    @FXML private HBox header;
    @FXML private VBox rowsBox;
    @FXML private Label message;

    public TransactionsController(TransactionsViewModel viewModel, Dialogs dialogs) {
        this.viewModel = viewModel;
        this.dialogs = dialogs;
    }

    @FXML
    private void initialize() {
        summary.textProperty().bind(viewModel.summaryProperty());
        message.textProperty().bind(viewModel.messageProperty());
        showOnlyWhen(message, Bindings.isNotEmpty(viewModel.messageProperty()));
        showOnlyWhen(summary, Bindings.isNotEmpty(viewModel.summaryProperty()));
        showOnlyWhen(header, Bindings.isNotEmpty(viewModel.rows()));

        showOnlyWhen(filterBar, viewModel.filterProperty().isNotNull());
        viewModel.filterProperty().addListener((obs, old, filter) -> renderFilter(filter));
        renderFilter(viewModel.filterProperty().get());
        showAll.setOnAction(event -> viewModel.filterBy(null));

        viewModel.rows().addListener((ListChangeListener<TransactionRow>) change -> render());
        render();
    }

    private void renderFilter(TransactionsViewModel.Filter filter) {
        filterChip.getChildren().clear();
        if (filter == null) {
            return;
        }
        var category = filter.category();
        if (category != null) {
            Region dot = new Region();
            dot.getStyleClass().addAll("swatch", "swatch-" + category.colorIndex());
            filterChip.getChildren().add(dot);
        }
        String text = filter.plan() == null ? category.name() : BudgetPlanLabels.label(filter.plan());
        if (filter.plan() != null && category != null) {
            text = t("{0} · {1}", text, category.name());
        }
        Label label = new Label(text);
        label.setWrapText(true);
        filterChip.getChildren().add(label);
    }

    private static void showOnlyWhen(Node node, javafx.beans.binding.BooleanBinding condition) {
        node.visibleProperty().bind(condition);
        node.managedProperty().bind(condition);
    }

    private void render() {
        rowsBox.getChildren().setAll(viewModel.rows().stream().map(this::row).toList());
    }

    private Node row(TransactionRow row) {
        Label date = label(row.date(), "tx-col-date", "muted");

        Label note = row.note() == null ? label(t("No note"), "tx-col-note", "muted") : label(row.note(), "tx-col-note");
        var allocation = row.source().allocation();
        if (allocation != null) {
            var unit = com.jeib.model.SupportedCurrency.valueOf(row.source().currency());
            var detail = t("Allocated") + " " + unit.format(allocation.amount());
            note.setText(row.note() == null ? detail : row.note() + " · " + detail);
            note.setTooltip(new javafx.scene.control.Tooltip(note.getText()));
        }
        note.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(note, Priority.ALWAYS);

        Region swatch = new Region();
        swatch.getStyleClass().addAll("swatch", "swatch-" + row.colorIndex());
        HBox category = new HBox(swatch, new Label(row.categoryName()));
        category.getStyleClass().add("tx-col-category");

        Label amount = label(row.amount(), "tx-col-amount", row.income() ? "amount-income" : "amount");

        Button edit = EditButton.create(() -> dialogs.openEditTransaction(row.source()));
        HBox line = new HBox(date, note, category, amount, edit);
        line.getStyleClass().add("tx-row");
        return line;
    }

    private static Label label(String text, String... styleClasses) {
        Label label = new Label(text);
        label.getStyleClass().addAll(styleClasses);
        return label;
    }
}
