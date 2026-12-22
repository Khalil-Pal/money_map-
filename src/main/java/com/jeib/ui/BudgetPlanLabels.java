package com.jeib.ui;

import static com.jeib.i18n.Messages.t;

import com.jeib.i18n.Messages;
import com.jeib.model.BudgetPlan;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.util.StringConverter;

final class BudgetPlanLabels {
    private BudgetPlanLabels() { }

    static String label(BudgetPlan plan) {
        return t("{0} · {1}", plan.name(), Messages.dateRange(plan.dates()));
    }

    /** The dropdown includes dates to distinguish plans. The summary already shows them. */
    static void bindPicker(ComboBox<BudgetPlan> picker, BudgetPlansViewModel plans) {
        picker.setConverter(converter());
        picker.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(BudgetPlan plan, boolean empty) {
                super.updateItem(plan, empty);
                setText(empty || plan == null ? null : plan.name());
            }
        });
        picker.setItems(plans.plans);
        picker.valueProperty().bindBidirectional(plans.selected);
    }

    static StringConverter<BudgetPlan> converter() {
        return new StringConverter<>() {
            @Override
            public String toString(BudgetPlan plan) {
                return plan == null ? "" : label(plan);
            }

            @Override
            public BudgetPlan fromString(String text) {
                throw new UnsupportedOperationException();
            }
        };
    }
}
