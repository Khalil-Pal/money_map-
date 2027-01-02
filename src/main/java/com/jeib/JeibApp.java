package com.jeib;

import com.jeib.db.Database;
import com.jeib.i18n.Language;
import com.jeib.i18n.Messages;
import com.jeib.repository.BudgetRepository;
import com.jeib.repository.BudgetPlanRepository;
import com.jeib.repository.CategoryRepository;
import com.jeib.repository.SettingsRepository;
import com.jeib.repository.RecurringRepository;
import com.jeib.repository.SavingsGoalRepository;
import com.jeib.repository.TransactionRepository;
import com.jeib.service.BackupService;
import com.jeib.service.BudgetService;
import com.jeib.service.BudgetPlanService;
import com.jeib.service.BudgetReportService;
import com.jeib.service.CrashLog;
import com.jeib.service.CategoryService;
import com.jeib.service.CurrencyService;
import com.jeib.service.PreferencesService;
import com.jeib.service.PlanningService;
import com.jeib.service.TransactionCommands;
import com.jeib.service.TransactionHistoryReset;
import com.jeib.service.TransactionService;
import com.jeib.service.UndoManager;
import com.jeib.service.UpdateService;
import com.jeib.ui.BackupsViewModel;
import com.jeib.ui.BudgetsController;
import com.jeib.ui.BudgetPlansViewModel;
import com.jeib.ui.CalendarController;
import com.jeib.ui.CalendarViewModel;
import com.jeib.ui.CategoriesController;
import com.jeib.ui.CategoriesViewModel;
import com.jeib.ui.CategoryDialogViewModel;
import com.jeib.ui.BudgetsViewModel;
import com.jeib.ui.DashboardController;
import com.jeib.ui.DataChanged;
import com.jeib.ui.DialogHost;
import com.jeib.ui.Dialogs;
import com.jeib.ui.HistoryViewModel;
import com.jeib.ui.GoalsController;
import com.jeib.ui.PlanningViewModel;
import com.jeib.ui.RecurringController;
import com.jeib.ui.ReportsController;
import com.jeib.ui.LanguageSwitcher;
import com.jeib.ui.LimitDialogViewModel;
import com.jeib.ui.LimitWatcher;
import com.jeib.ui.MainController;
import com.jeib.ui.MainViewModel;
import com.jeib.ui.Navigation;
import com.jeib.ui.QuickAddViewModel;
import com.jeib.ui.SettingsController;
import com.jeib.ui.SettingsViewModel;
import com.jeib.ui.SetupViewModel;
import com.jeib.ui.WalletDialogs;
import com.jeib.ui.WalletViewModel;
import com.jeib.ui.Toasts;
import com.jeib.ui.ThemeMode;
import com.jeib.ui.TransactionDialogViewModel;
import com.jeib.ui.TransactionsController;
import com.jeib.ui.TransactionsViewModel;
import com.jeib.ui.UpdatesViewModel;
import com.jeib.ui.WindowsTitleBar;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.Objects;
import javafx.application.Application;
import javafx.geometry.NodeOrientation;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

public class JeibApp extends Application {

    /** The main window's content and its view-model, so callers can start loading. */
    public record MainWindow(Parent root, MainViewModel viewModel, BudgetPlansViewModel budgetPlans) {
    }

    /**
     * Builds every repository, service, view-model, and controller for one database. The only place
     * that wires the app together; also used by tools/Snap.java.
     *
     * Texts and the left/right direction come from {@link Messages}, so set the language first.
     *
     * @param clock     the system clock in the app; a fixed one in tools and tests
     * @param rebuildIn called after the user picks another language, to rebuild the window in it
     */
    public static MainWindow createMainWindow(Database database, Clock clock, Consumer<Language> rebuildIn,
                                              CrashLog crashLog) throws IOException {
        return createMainWindow(database, clock, rebuildIn, crashLog, null, ThemeMode.LIGHT);
    }

    private static MainWindow createMainWindow(Database database, Clock clock, Consumer<Language> rebuildIn,
                                               CrashLog crashLog, String selectedPlanId, ThemeMode initialThemeMode)
            throws IOException {
        // JavaFX's calendar popup gets its month and weekday names from the format locale.
        Locale.setDefault(Locale.Category.FORMAT, Messages.locale());
        PreferencesService preferences = new PreferencesService(new SettingsRepository(database));
        LanguageSwitcher languages = new LanguageSwitcher(preferences, rebuildIn);
        CategoryRepository categoryRepository = new CategoryRepository(database, clock);
        CategoryService categoryService = new CategoryService(categoryRepository);
        CurrencyService currencyService = new CurrencyService(new SettingsRepository(database));
        TransactionRepository transactionRepository = new TransactionRepository(database, clock);
        BudgetPlanRepository planRepository = new BudgetPlanRepository(database, clock);
        TransactionService transactionService = new TransactionService(
                transactionRepository, categoryRepository, currencyService, clock, planRepository);
        BudgetService budgetService = new BudgetService(new BudgetRepository(database, clock), transactionRepository,
                categoryRepository, currencyService);
        BudgetPlanService planService = new BudgetPlanService(planRepository, transactionRepository,
                categoryService, currencyService);
        var reports = new BudgetReportService(planRepository, transactionRepository, categoryService, currencyService, clock);
        BudgetPlansViewModel plans = new BudgetPlansViewModel(planService, clock, selectedPlanId);
        CalendarViewModel calendar = new CalendarViewModel(new SettingsRepository(database), transactionRepository,
                categoryService, clock);
        // One undo history for the session; every UI change goes through these commands.
        TransactionCommands transactionCommands = new TransactionCommands(transactionService, new UndoManager());
        var historyReset = new TransactionHistoryReset(database, transactionCommands.history(), clock);
        var planning = new PlanningViewModel(new PlanningService(new RecurringRepository(database, clock),
                new SavingsGoalRepository(database, clock), categoryService, currencyService, clock));

        MainViewModel main = new MainViewModel(database, categoryRepository, currencyService, planRepository,
                preferences, clock, initialThemeMode);
        // Any save, delete, undo, or limit change fires this; every page that shows data listens.
        DataChanged dataChanged = new DataChanged();
        var wallet = new WalletViewModel(transactionRepository, transactionCommands, currencyService, clock);
        dataChanged.listen(wallet::reload);
        planning.onGoalsChanged(wallet::reload);
        TransactionsViewModel transactions = new TransactionsViewModel(transactionService,
                categoryService, main.monthProperty(), main.customRangeProperty(), main.readyProperty());
        BudgetsViewModel budgets = new BudgetsViewModel(budgetService, main.monthProperty(), main.readyProperty());
        Navigation navigation = new Navigation(transactions, main);
        CategoriesViewModel categoriesPage = new CategoriesViewModel(categoryService, main.readyProperty());
        Toasts toasts = new Toasts();
        LimitWatcher limitWatcher = new LimitWatcher(budgetService, clock, toasts::show);
        dataChanged.listen(transactions::load);
        dataChanged.listen(budgets::load);
        dataChanged.listen(categoriesPage::load);
        dataChanged.listen(planning::reload);
        dataChanged.listen(plans::reload);
        dataChanged.listen(calendar::reload);
        dataChanged.listen(limitWatcher::check);
        // First snapshot for the alerts (silent), and a refresh once setup has chosen the currency.
        main.readyProperty().addListener((obs, was, ready) -> {
            if (ready) {
                limitWatcher.check();
                plans.reload();
                calendar.initialize();
                if (!main.setupNeededProperty().get()) {
                    planning.reload();
                }
            }
        });
        HistoryViewModel history = new HistoryViewModel(transactionCommands.history(), dataChanged, toasts::show);
        SettingsViewModel settings = new SettingsViewModel(currencyService, budgetService, dataChanged, toasts::show);
        UpdatesViewModel updates = new UpdatesViewModel(new UpdateService());
        dataChanged.listen(settings::load); // a rate can also change in the transaction dialog
        // After a restore every view-model must read the new file: rebuild the window like a language switch.
        BackupsViewModel backups = new BackupsViewModel(new BackupService(database, clock),
                () -> rebuildIn.accept(Messages.language()), toasts::show);
        main.readyProperty().addListener((obs, was, ready) -> {
            if (ready) {
                backups.backupIfNeeded(); // the daily copy, once the schema is up to date
            }
        });
        crashLog.onCrash(error -> javafx.application.Platform.runLater(() -> toasts.show(
                Messages.t("Something went wrong. Details were saved to the crash log."), Messages.t("Report"),
                () -> Dialogs.reportProblem(crashLog, toasts))));
        main.readyProperty().addListener((obs, was, ready) -> {
            if (ready) {
                settings.load();
                if (!main.currencySetupNeeded()) wallet.reload();
            }
        });
        QuickAddViewModel quickAdd = new QuickAddViewModel(transactionCommands, categoryService, currencyService,
                clock, dataChanged);
        DialogHost dialogHost = new DialogHost();
        var walletDialogs = new WalletDialogs(dialogHost, wallet, dataChanged);
        quickAdd.onAdded(entry -> walletDialogs.offer(entry, () -> {}));
        Dialogs dialogs = new Dialogs(dialogHost, walletDialogs,
                () -> new SetupViewModel(currencyService, languages),
                () -> new TransactionDialogViewModel(transactionCommands, categoryService, currencyService, clock, planService),
                (line, mainCurrency) -> new LimitDialogViewModel(budgetService, line, mainCurrency),
                (category, kind) -> new CategoryDialogViewModel(categoryService, category, kind),
                dataChanged, toasts);
        Consumer<Boolean> openPlan = firstPlan -> dialogs.openBudgetPlan(planService, categoryService,
                currencyService, LocalDate.now(clock), firstPlan, plan -> {
                    plans.selectCreatedPlan(plan);
                    if (firstPlan) {
                        main.setupDone();
                    }
                });

        FXMLLoader loader = new FXMLLoader(Objects.requireNonNull(JeibApp.class.getResource("ui/main.fxml")));
        loader.setResources(Messages.bundle()); // text="%Show all" in FXML is translated
        // fx:include uses the same factory, so it must know every controller type.
        loader.setControllerFactory(type -> {
            if (type == MainController.class) {
                return new MainController(main, dialogHost, dialogs, toasts, history, quickAdd, navigation, languages,
                        () -> openPlan.accept(true));
            }
            if (type == DashboardController.class) {
                return new DashboardController(navigation, plans, () -> openPlan.accept(false), wallet, walletDialogs);
            }
            if (type == SettingsController.class) {
                return new SettingsController(settings, main, database.file(), languages, backups, toasts, updates,
                        () -> dialogs.openDataReset(historyReset, () -> rebuildIn.accept(
                                Language.forLocale(Locale.getDefault(Locale.Category.DISPLAY)))));
            }
            if (type == RecurringController.class) {
                return new RecurringController(planning);
            }
            if (type == GoalsController.class) {
                return new GoalsController(planning);
            }
            if (type == CategoriesController.class) {
                return new CategoriesController(categoriesPage, dialogs);
            }
            if (type == BudgetsController.class) {
                return new BudgetsController(budgets, dialogs, plans, navigation, () -> openPlan.accept(false));
            }
            if (type == CalendarController.class) {
                return new CalendarController(calendar, dialogs, plans);
            }
            if (type == ReportsController.class) {
                return new ReportsController(plans, reports, toasts);
            }
            if (type == TransactionsController.class) {
                return new TransactionsController(transactions, dialogs);
            }
            throw new IllegalArgumentException("No controller for " + type);
        });
        Parent root = loader.load();
        // Arabic mirrors the whole window: sidebar on the right, text and rows right-to-left.
        root.setNodeOrientation(Messages.rightToLeft() ? NodeOrientation.RIGHT_TO_LEFT : NodeOrientation.LEFT_TO_RIGHT);
        return new MainWindow(root, main, plans);
    }

    private Database database;
    private CrashLog crashLog;
    private Stage stage;
    private MainWindow window;
    private ThemeMode initialThemeMode;
    // The local time zone decides "today" and which month the app opens on.
    private final Clock clock = Clock.systemDefaultZone();

    /** Reads the initial language and theme before the JavaFX window is shown. */
    @Override
    public void init() {
        database = Database.openDefault();
        // Errors nothing else catches go to logs/jeib.log from here on (feature 37).
        crashLog = new CrashLog(database.file().getParent(), clock);
        crashLog.install();
        Messages.setLanguage(savedLanguage(database));
        initialThemeMode = savedTheme(database);
    }

    /** An explicit choice takes priority over the system's display language. */
    static Language savedLanguage(Database database) {
        if (Files.exists(database.file())) {
            try {
                var saved = new PreferencesService(new SettingsRepository(database)).language();
                if (saved.isPresent()) {
                    return saved.get();
                }
            } catch (Exception e) {
                // An old or damaged file: fall back to the system language.
            }
        }
        return Language.forLocale(Locale.getDefault(Locale.Category.DISPLAY));
    }

    private static ThemeMode savedTheme(Database database) {
        if (Files.exists(database.file())) {
            try {
                var preferences = new PreferencesService(new SettingsRepository(database));
                return ThemeMode.parse(preferences.theme().orElse(null));
            } catch (java.sql.SQLException ignored) {
                // The first migration may not have created settings yet.
            }
        }
        return ThemeMode.LIGHT;
    }

    @Override
    public void start(Stage stage) throws IOException {
        this.stage = stage;
        window = createMainWindow(database, clock, this::rebuildIn, crashLog, null, initialThemeMode);

        stage.setScene(new Scene(window.root(), 1280, 800));
        stage.setTitle("Jeib");
        stage.getIcons().add(new Image(Objects.requireNonNull(
                JeibApp.class.getResourceAsStream("ui/logo.png"))));
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        window.viewModel().load();
        stage.show();
        WindowsTitleBar.applyTo(stage.getScene(), window.viewModel().themeProperty().get());
    }

    /** Switches the language: rebuilds the window's content in it, keeping the same window. */
    private void rebuildIn(Language language) {
        // A soft fade instead of a jump: out, rebuild in the new language, back in.
        com.jeib.ui.ThemeTransition.fadeOut(stage.getScene().getRoot(), () -> {
            Messages.setLanguage(language);
            try {
                window = createMainWindow(database, clock, this::rebuildIn, crashLog,
                        window.budgetPlans().selectedPlanId(), window.viewModel().themeModeProperty().get());
                stage.getScene().setRoot(window.root());
                com.jeib.ui.ThemeTransition.fadeIn(window.root());
                window.viewModel().load();
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    public static void main(String[] args) {
        launch(JeibApp.class, args);
    }
}
