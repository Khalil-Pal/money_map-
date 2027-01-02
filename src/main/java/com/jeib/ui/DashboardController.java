package com.jeib.ui;

import com.jeib.model.BudgetPlan;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** Displays the selected saved plan and links its numbers to the underlying expenses. */
public final class DashboardController {

    private final WalletViewModel wallet;
    private final WalletDialogs walletDialogs;
    @FXML private javafx.scene.control.Label cashBalance;
    @FXML private javafx.scene.control.Label savingsBalance;
    @FXML private Button editBalance;
    private final Navigation navigation;
    private final BudgetPlansViewModel plans;
    private final Runnable createPlan;

    @FXML private HBox planControls;
    @FXML private ComboBox<BudgetPlan> dashboardPlan;
    @FXML private Button viewPlanTransactions;
    @FXML private VBox emptyPlans;
    @FXML private Button createBudgetPlan;
    @FXML private BudgetPlanDetails planOverview;

    public DashboardController(Navigation navigation, BudgetPlansViewModel plans, Runnable createPlan,
                               WalletViewModel wallet, WalletDialogs walletDialogs) {
        this.wallet = wallet;
        this.walletDialogs = walletDialogs;
        this.navigation = navigation;
        this.plans = plans;
        this.createPlan = createPlan;
    }

    @FXML
    private void initialize() {
        cashBalance.textProperty().bind(wallet.available);
        savingsBalance.textProperty().bind(wallet.saved);
        editBalance.disableProperty().bind(wallet.saved.isEmpty());
        editBalance.setOnAction(event -> walletDialogs.editOpening());
        BudgetPlanLabels.bindPicker(dashboardPlan, plans);
        planControls.visibleProperty().bind(plans.selected.isNotNull());
        planControls.managedProperty().bind(planControls.visibleProperty());
        emptyPlans.visibleProperty().bind(plans.listLoaded.and(plans.selected.isNull()).and(plans.error.isEqualTo("")));
        emptyPlans.managedProperty().bind(emptyPlans.visibleProperty());
        planOverview.bind(plans, navigation, BudgetPlanDetails.Page.DASHBOARD);
        viewPlanTransactions.setOnAction(event -> navigation.openPlanTransactions(plans.selected.get(), null));
        viewPlanTransactions.disableProperty().bind(plans.selected.isNull());
        createBudgetPlan.setOnAction(event -> createPlan.run());
    }
}
