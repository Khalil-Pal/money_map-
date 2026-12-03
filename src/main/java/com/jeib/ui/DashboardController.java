package com.jeib.ui;

import static com.jeib.i18n.Messages.t;

import com.jeib.i18n.Messages;
import com.jeib.model.BudgetPlan;
import com.jeib.service.BudgetPlanService.Summary;
import java.util.List;
import java.util.stream.Collectors;
import javafx.fxml.FXML;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ProgressBar;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;

/** Displays the selected saved plan and links its numbers to the underlying expenses. */
public final class DashboardController {

    private static final double DONUT_RADIUS = 76;

    private final Navigation navigation;
    private final BudgetPlansViewModel plans;
    private final Runnable createPlan;

    @FXML private HBox planControls;
    @FXML private ComboBox<BudgetPlan> dashboardPlan;
    @FXML private Button viewPlanTransactions;
    @FXML private Label message;
    @FXML private VBox emptyPlans;
    @FXML private Button createBudgetPlan;
    @FXML private VBox planOverview;
    @FXML private Label warning;
    @FXML private HBox cards;
    @FXML private VBox progressCard;
    @FXML private VBox chartCard;

    public DashboardController(Navigation navigation, BudgetPlansViewModel plans, Runnable createPlan) {
        this.navigation = navigation;
        this.plans = plans;
        this.createPlan = createPlan;
    }

    @FXML
    private void initialize() {
        dashboardPlan.setConverter(BudgetPlanLabels.converter());
        dashboardPlan.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(BudgetPlan plan, boolean empty) {
                super.updateItem(plan, empty);
                setText(empty || plan == null ? null : plan.name());
            }
        });
        dashboardPlan.setItems(plans.plans);
        dashboardPlan.valueProperty().bindBidirectional(plans.selected);
        viewPlanTransactions.setOnAction(event -> navigation.openPlanTransactions(plans.selected.get(), null));
        viewPlanTransactions.disableProperty().bind(plans.selected.isNull());
        createBudgetPlan.setOnAction(event -> createPlan.run());
        plans.listLoaded.addListener((obs, before, after) -> render());
        plans.selected.addListener((obs, before, after) -> render());
        plans.summary.addListener((obs, before, after) -> render());
        plans.error.addListener((obs, before, after) -> render());
        render();
    }

    private void render() {
        BudgetPlan selected = plans.selected.get();
        Summary summary = plans.summary.get();
        String error = plans.error.get();
        boolean loaded = plans.listLoaded.get();
        boolean hasSummary = summary != null && summary.plan().equals(selected);
        show(planControls, selected != null);
        show(emptyPlans, loaded && selected == null && error.isBlank());
        show(planOverview, hasSummary);

        String status = error;
        if (status.isBlank() && !loaded) {
            status = t("Loading budget plans…");
        } else if (status.isBlank() && selected != null && !hasSummary) {
            status = t("Loading budget plan…");
        }
        message.setText(status);
        show(message, !status.isBlank());
        if (hasSummary) {
            renderPlan(summary);
        }
    }

    private void renderPlan(Summary summary) {
        var plan = summary.plan();
        var currency = plan.currency();
        boolean missingRates = !summary.missingRates().isEmpty();
        if (missingRates) {
            String codes = summary.missingRates().stream().map(Enum::name).sorted().collect(Collectors.joining(", "));
            warning.setText(t("Some spending is missing exchange rates: {0}.", Messages.ltr(codes)));
        }
        show(warning, missingRates);

        long remaining = summary.remainingMinor();
        String remainingValue = remaining < 0 ? t("Over by {0}", currency.format(-remaining)) : currency.format(remaining);
        var perDay = summary.leftPerDay();
        String dailyValue = "—";
        String dailyNote;
        if (perDay == null) {
            dailyNote = t("This budget plan has ended.");
        } else if (missingRates) {
            dailyNote = t("Set exchange rates to calculate this amount.");
        } else {
            dailyValue = currency.format(perDay.perDayMinor());
            dailyNote = perDay.daysLeft() == 1 ? t("1 day left") : t("{0} days left", perDay.daysLeft());
        }

        cards.getChildren().setAll(
                kpi("spentCard", t("Spent in this period"), currency.format(summary.spentMinor()),
                        t("Budget limit: {0}", currency.format(plan.limitMinor())), false,
                        () -> navigation.openPlanTransactions(plan, null)),
                kpi("remainingCard", t("Remaining"), remainingValue, null, remaining < 0, navigation::openBudgets),
                kpi("perDayCard", t("Left per day"), dailyValue, dailyNote, remaining < 0 && perDay != null, null));
        renderProgress(summary);
        renderChart(summary);
    }

    private void renderProgress(Summary summary) {
        Label title = styled(t("Budget progress"), "card-title");
        Label dates = muted(Messages.dateRange(summary.plan().dates()));
        HBox heading = new HBox(12, title, spacer(), dates);
        heading.getStyleClass().add("card-header");

        ProgressBar bar = new ProgressBar(Math.min(1.0, summary.percentUsed() / 100.0));
        bar.setId("planProgress");
        bar.getStyleClass().addAll("limit-bar", switch (summary.status()) {
            case EXCEEDED -> "limit-bar-exceeded";
            case WARNING -> "limit-bar-warning";
            default -> "limit-bar-ok";
        });
        bar.setMaxWidth(Double.MAX_VALUE);
        Label percent = muted(t("{0} used", Messages.ltr(summary.percentUsed() + "%")));
        HBox status = new HBox(12, StatusTile.of(summary.status()), spacer(), percent);
        status.getStyleClass().add("card-header");
        progressCard.getChildren().setAll(heading, bar, status);
    }

    private void renderChart(Summary summary) {
        Label title = styled(t("Where it went"), "card-title");
        List<DashboardData.Slice> slices = DashboardData.slices(summary);
        if (slices.isEmpty()) {
            Label empty = muted(summary.missingRates().isEmpty()
                    ? t("No spending recorded for this plan yet.") : t("No converted spending to show."));
            chartCard.getChildren().setAll(title, empty);
            return;
        }
        VBox legend = new VBox(2);
        HBox.setHgrow(legend, Priority.ALWAYS);
        for (var slice : slices) {
            Region swatch = new Region();
            swatch.getStyleClass().addAll("swatch", "swatch-" + slice.category().colorIndex());
            Label name = new Label(slice.category().name());
            name.setWrapText(true);
            name.setMinWidth(0);
            name.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(name, Priority.ALWAYS);
            Label amount = new Label(summary.plan().currency().format(slice.amountMinor()));
            amount.setMinWidth(Region.USE_PREF_SIZE);
            // A small but real amount shouldn't read as zero percent.
            Label percent = styled(Messages.ltr(slice.percent() == 0 ? "<1%" : slice.percent() + "%"), "legend-percent");
            HBox row = new HBox(8, swatch, name, amount, percent);
            row.getStyleClass().add("legend-row");
            clickable(row, () -> navigation.openPlanTransactions(summary.plan(), slice.category()));
            legend.getChildren().add(row);
        }
        HBox body = new HBox(24, donut(summary, slices), legend);
        body.getStyleClass().add("chart-body");
        chartCard.getChildren().setAll(title, body);
    }

    private static Node donut(Summary summary, List<DashboardData.Slice> slices) {
        Circle track = new Circle(DONUT_RADIUS);
        track.getStyleClass().add("donut-track");
        Group rings = new Group(track);
        double start = 90;
        for (var slice : slices) {
            double length = 360.0 * slice.amountMinor() / summary.spentMinor();
            double drawn = slices.size() > 1 && length > 3 ? length - 1.5 : length;
            Arc arc = new Arc(0, 0, DONUT_RADIUS, DONUT_RADIUS, start, -drawn);
            arc.setType(ArcType.OPEN);
            arc.getStyleClass().addAll("donut-slice", "slice-" + slice.category().colorIndex());
            rings.getChildren().add(arc);
            start -= length;
        }
        Label total = styled(summary.plan().currency().format(summary.spentMinor()), "donut-total");
        VBox center = new VBox(total, muted(t("spent")));
        center.getStyleClass().add("donut-center");
        StackPane donut = new StackPane(rings, center);
        donut.getStyleClass().add("donut");
        return donut;
    }

    private static Node kpi(String id, String caption, String value, String note, boolean danger, Runnable action) {
        Label amount = styled(value, danger ? "kpi-value-danger" : "kpi-value");
        amount.setWrapText(true);
        amount.setMinHeight(Region.USE_PREF_SIZE);
        VBox card = new VBox(styled(caption, "kpi-caption"), amount);
        if (note != null) {
            card.getChildren().add(muted(note));
        }
        card.setId(id);
        card.getStyleClass().addAll("card", "kpi-card");
        card.setMinWidth(0);
        card.setPrefWidth(0);
        HBox.setHgrow(card, Priority.ALWAYS);
        if (action != null) {
            card.getStyleClass().add("clickable-card");
            clickable(card, action);
        }
        return card;
    }

    private static Region spacer() {
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return spacer;
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static Label muted(String text) {
        Label label = styled(text, "muted");
        label.setWrapText(true);
        return label;
    }

    private static Label styled(String text, String styleClass) {
        Label label = new Label(text);
        label.getStyleClass().add(styleClass);
        return label;
    }

    private static void clickable(Region node, Runnable action) {
        node.setFocusTraversable(true);
        node.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                action.run();
            }
        });
        node.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER || event.getCode() == KeyCode.SPACE) {
                action.run();
                event.consume();
            }
        });
    }
}
