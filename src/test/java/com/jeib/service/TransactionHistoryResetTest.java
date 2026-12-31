package com.jeib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jeib.db.Database;
import com.jeib.model.DateRange;
import com.jeib.model.SupportedCurrency;
import com.jeib.model.Transaction;
import com.jeib.model.TransactionType;
import com.jeib.repository.BudgetPlanRepository;
import com.jeib.repository.CategoryRepository;
import com.jeib.repository.RecurringRepository;
import com.jeib.repository.SavingsGoalRepository;
import com.jeib.repository.SettingsRepository;
import com.jeib.repository.TransactionRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TransactionHistoryResetTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-21T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.now(CLOCK);
    private static final DateRange RANGE = new DateRange(TODAY, TODAY);

    @TempDir Path folder;
    private Database database;
    private TransactionRepository transactions;
    private BudgetPlanRepository plans;
    private TransactionCommands commands;
    private TransactionHistoryReset reset;
    private String category;

    @BeforeEach
    void setUp() throws Exception {
        database = new Database(folder.resolve("jeib.db"));
        database.migrate();
        var categoryRepo = new CategoryRepository(database, CLOCK);
        var categories = new CategoryService(categoryRepo);
        var expense = categories.list().stream().filter(row -> row.kind() == TransactionType.EXPENSE).findFirst().orElseThrow();
        category = expense.id();
        var currencies = new CurrencyService(new SettingsRepository(database));
        currencies.setMainCurrency(SupportedCurrency.USD);
        transactions = new TransactionRepository(database, CLOCK);
        plans = new BudgetPlanRepository(database, CLOCK);
        var budgets = new BudgetPlanService(plans, transactions, categories, currencies);
        budgets.create("Trip 旅行", TODAY, TODAY, "100", SupportedCurrency.USD, Set.of(category));
        var planning = new PlanningService(new RecurringRepository(database, CLOCK),
                new SavingsGoalRepository(database, CLOCK), categories, currencies, CLOCK);
        planning.createPayment("Internet bill", "25", "31", expense, SupportedCurrency.USD);
        planning.createGoal("Laptop savings", "1000", SupportedCurrency.USD);
        commands = new TransactionCommands(new TransactionService(transactions, categoryRepo, currencies, CLOCK, plans),
                new UndoManager());
        reset = new TransactionHistoryReset(database, commands.history(), CLOCK);
    }

    @Test
    void failureToSaveThePdfKeepsAllTransactionsAndUndo() throws Exception {
        add("Original");
        Path daily = new BackupService(database, CLOCK).backupIfNeeded().orElseThrow().file();
        Path existing = folder.resolve("existing.pdf");
        Files.writeString(existing, "do not overwrite");

        assertThrows(IOException.class, () -> reset.execute(existing));
        assertEquals("do not overwrite", Files.readString(existing));
        assertTrue(Files.exists(daily));
        assertTrue(plans.hasCreatedPlan());
        assertEquals(1, transactions.findByRange(RANGE).size());
        assertTrue(commands.history().canUndo());
    }

    @Test
    void exportsAcrossPagesBeforeResettingEverything() throws Exception {
        var first = add("غداء Lunch");
        for (int i = 0; i < 65; i++) {
            add("Example " + i);
        }
        Path pdf = folder.resolve("export.pdf");

        assertEquals(66, reset.execute(pdf));
        String document = Files.readString(pdf, StandardCharsets.ISO_8859_1);
        assertTrue(document.startsWith("%PDF-1.4"));
        var pages = Pattern.compile("/Type /Pages /Count (\\d+)").matcher(document);
        assertTrue(pages.find());
        assertTrue(Integer.parseInt(pages.group(1)) > 1);
        for (String content : new String[] {"غداء Lunch", "Trip 旅行", "Internet bill", "Laptop savings"}) {
            assertTrue(document.contains(HexFormat.of().formatHex(content.getBytes(StandardCharsets.UTF_16BE))), content);
        }
        assertTrue(transactions.findByRange(RANGE).isEmpty());
        assertEquals(2, transactions.findById(first.id()).orElseThrow().version());
        assertFalse(commands.history().canUndo());
        assertFalse(commands.history().canRedo());
        assertTrue(plans.list().isEmpty());
        assertFalse(plans.hasCreatedPlan());
        assertTrue(new SettingsRepository(database).get(CurrencyService.MAIN_KEY).isEmpty());
        try (var connection = database.connect(); var statement = connection.createStatement()) {
            for (String table : java.util.List.of("budgets", "savings_goals", "recurring_payments", "accounts")) {
                try (var rows = statement.executeQuery("SELECT count(*) FROM " + table + " WHERE deleted=0")) {
                    assertEquals(0, rows.getInt(1), table);
                }
            }
        }
        assertEquals(11, new CategoryRepository(database, CLOCK).findActive().size());
    }

    @Test
    void canClearWithoutCreatingAFile() throws Exception {
        add("Original");
        add("Another");
        commands.history().undo();
        assertTrue(commands.history().canRedo());
        assertEquals(1, reset.execute(null));
        assertTrue(transactions.findByRange(RANGE).isEmpty());
        assertFalse(commands.history().canUndo());
        assertFalse(commands.history().canRedo());
        try (var files = Files.list(folder)) {
            assertFalse(files.anyMatch(path -> path.getFileName().toString().endsWith(".pdf")));
        }
    }

    @Test
    void resetRemovesDailyAndRestoreCopiesButLeavesManualExports() throws Exception {
        var backups = new BackupService(database, CLOCK);
        Path daily = backups.backupIfNeeded().orElseThrow().file();
        Path safety = backups.folder().resolve("jeib-before-restore-2026-11-21T12-00-00-000Z.db");
        Path manual = backups.folder().resolve("manual.db");
        Files.copy(daily, safety);
        Files.copy(daily, manual);
        reset.execute(null);
        assertFalse(Files.exists(daily));
        assertFalse(Files.exists(safety));
        assertTrue(Files.exists(manual));
    }

    @Test
    void upgradeKeepsExistingPlanLinksAndSpending() throws Exception {
        var path = folder.resolve("old.db");
        org.flywaydb.core.Flyway.configure().dataSource("jdbc:sqlite:" + path + "?foreign_keys=on", null, null)
                .target("5").load().migrate();
        var legacy = new Database(path);
        var categories = new CategoryRepository(legacy, CLOCK);
        var currency = new CurrencyService(new SettingsRepository(legacy));
        currency.setMainCurrency(SupportedCurrency.USD);
        var entries = new TransactionRepository(legacy, CLOCK);
        var oldPlans = new BudgetPlanRepository(legacy, CLOCK);
        var budgets = new BudgetPlanService(oldPlans, entries, new CategoryService(categories), currency);
        var plan = budgets.create("Travels", TODAY, TODAY, "100", SupportedCurrency.USD, Set.of(category));
        var ledger = new TransactionCommands(new TransactionService(entries, categories, currency, CLOCK, oldPlans),
                new UndoManager());
        var entry = ledger.add(new TransactionInput(TransactionType.EXPENSE, "12", SupportedCurrency.USD,
                TODAY, category, "Lunch", plan.id()));

        legacy.migrate();
        assertEquals(plan, oldPlans.find(plan.id()).orElseThrow());
        assertEquals(entry, entries.findById(entry.id()).orElseThrow());
        assertEquals(1200, budgets.summarize(plan, TODAY).spentMinor());
        try (var db = legacy.connect(); var sql = db.createStatement(); var rows = sql.executeQuery("PRAGMA foreign_key_check")) {
            assertFalse(rows.next());
        }
    }

    @Test
    void amountChangePreservesLinkedSpendingAndRejectsStaleEdits() throws Exception {
        var service = new BudgetPlanService(plans, transactions,
                new CategoryService(new CategoryRepository(database, CLOCK)),
                new CurrencyService(new SettingsRepository(database)));
        var plan = plans.list().getFirst();
        commands.add(new TransactionInput(TransactionType.EXPENSE, "12.50", SupportedCurrency.USD,
                TODAY, category, "Lunch", plan.id()));
        assertThrows(ValidationException.class, () -> service.changeAmount(plan, "0"));
        service.changeAmount(plan, "55,20");
        assertThrows(ValidationException.class, () -> service.changeAmount(plan, "80"));
        var updated = plans.find(plan.id()).orElseThrow();
        assertEquals(5520, updated.limitMinor());
        assertEquals(plan.categoryIds(), updated.categoryIds());
        var summary = service.summarize(updated, TODAY);
        assertEquals(1250, summary.spentMinor());
        assertEquals(4270, summary.remainingMinor());
    }

    private Transaction add(String note) throws SQLException {
        return commands.add(new TransactionInput(TransactionType.EXPENSE, "12.50", SupportedCurrency.USD,
                TODAY, category, note));
    }
}
