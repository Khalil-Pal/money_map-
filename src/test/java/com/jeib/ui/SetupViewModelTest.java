package com.jeib.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jeib.db.Database;
import com.jeib.model.SupportedCurrency;
import com.jeib.repository.BudgetPlanRepository;
import com.jeib.repository.BudgetRepository;
import com.jeib.repository.SettingsRepository;
import com.jeib.service.CurrencyService;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SetupViewModelTest {

    @TempDir
    Path tempDir;

    @Test
    void newInstallAndCurrencySelectionLeavePlansAndMonthlyLimitsEmpty() throws SQLException {
        Database database = new Database(tempDir.resolve("fresh.db"));
        database.migrate();
        var plans = new BudgetPlanRepository(database, Clock.systemUTC());
        var limits = new BudgetRepository(database, Clock.systemUTC());
        assertFalse(plans.hasCreatedPlan());
        assertTrue(limits.findDefaults().isEmpty());

        var setup = new SetupViewModel(new CurrencyService(new SettingsRepository(database)), null);
        setup.saveNow(SupportedCurrency.RUB);
        database.migrate(); // Reopening Jeib before the first plan is saved.
        assertFalse(plans.hasCreatedPlan());
        assertTrue(plans.list().isEmpty());
        assertTrue(limits.findDefaults().isEmpty());
    }

    @Test
    void continueIsOnlyPossibleOnceACurrencyIsChosen() throws SQLException {
        Database database = new Database(tempDir.resolve("test.db"));
        database.migrate();
        CurrencyService currencies = new CurrencyService(new SettingsRepository(database));
        SetupViewModel viewModel = new SetupViewModel(currencies, null);

        assertFalse(viewModel.canSave().get());
        assertFalse(currencies.requiresFirstPlan());
        viewModel.choiceProperty().set(SupportedCurrency.ILS);
        assertTrue(viewModel.canSave().get());

        viewModel.saveNow(viewModel.choiceProperty().get());
        assertEquals(Optional.of(SupportedCurrency.ILS), currencies.mainCurrency());
        assertTrue(currencies.requiresFirstPlan());
    }
}
