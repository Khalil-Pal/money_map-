package com.jeib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jeib.db.Database;
import com.jeib.i18n.Language;
import com.jeib.i18n.Messages;
import com.jeib.model.BudgetPlan;
import com.jeib.model.SupportedCurrency;
import com.jeib.model.Transaction;
import com.jeib.model.TransactionType;
import com.jeib.repository.BudgetPlanRepository;
import com.jeib.repository.CategoryRepository;
import com.jeib.repository.SettingsRepository;
import com.jeib.repository.TransactionRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BudgetReportServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-23T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate START = LocalDate.of(2026, 11, 1);
    private static final LocalDate END = LocalDate.of(2026, 11, 22);

    @TempDir Path folder;
    private BudgetReportService reports;
    private BudgetPlanService plans;
    private TransactionRepository transactions;
    private String food;

    @BeforeEach
    void setup() throws Exception {
        var database = new Database(folder.resolve("jeib.db"));
        database.migrate();
        var categories = new CategoryService(new CategoryRepository(database, CLOCK));
        food = categories.list(Language.ENGLISH).stream().filter(row -> row.name().equals("Food"))
                .findFirst().orElseThrow().id();
        var currency = new CurrencyService(new SettingsRepository(database));
        currency.setMainCurrency(SupportedCurrency.USD);
        currency.setRate(SupportedCurrency.ILS, "0.25");
        var planRepository = new BudgetPlanRepository(database, CLOCK);
        transactions = new TransactionRepository(database, CLOCK);
        plans = new BudgetPlanService(planRepository, transactions, categories, currency);
        reports = new BudgetReportService(planRepository, transactions, categories, currency, CLOCK);
    }

    @Test
    void usesInclusiveDatesButOpensExportTheDayAfterThePlanEnds() throws Exception {
        var stillRunning = plan("Still running", END.plusDays(1));
        assertFalse(reports.canExport(stillRunning));
        Path result = folder.resolve("unfinished.pdf");
        assertThrows(ValidationException.class,
                () -> reports.export(stillRunning.id(), Language.ENGLISH, BudgetReportService.Format.PDF, result));
        assertFalse(Files.exists(result));
        assertTrue(reports.canExport(plan("Completed", END)));
    }

    @Test
    void exportsOnlyLiveAssignedExpensesAndKeepsOriginalCurrenciesInTheLedger() throws Exception {
        var plan = plan("November", END);
        var other = plan("Another plan", END);
        add(plan, START, 1_025, "USD", "First");
        add(plan, END, 8_000, "ILS", "Last");
        add(other, END, 4_000, "USD", "Another plan");
        add(plan, END.plusDays(1), 4_000, "USD", "Outside");
        transactions.softDelete(add(plan, END, 5_000, "USD", "Deleted").id());

        var report = reports.load(plan.id(), Language.ARABIC);
        assertEquals(3_025, report.summary().spentMinor());
        assertEquals(6_975, report.summary().remainingMinor());
        assertEquals(List.of("Last", "First"), report.transactions().stream().map(Transaction::note).toList());
        assertEquals(Messages.translate(Language.ARABIC, "Food"), report.category(report.transactions().getFirst()));

        Path excel = folder.resolve("report.xlsx");
        reports.export(plan.id(), Language.ARABIC, BudgetReportService.Format.EXCEL, excel);
        try (var workbook = new XSSFWorkbook(Files.newInputStream(excel))) {
            assertEquals(2, workbook.getNumberOfSheets());
            var summary = workbook.getSheetAt(0);
            assertTrue(summary.isRightToLeft());
            assertEquals(2, summary.getDrawingPatriarch().getCharts().size());
            assertEquals("30.25", summary.getRow(5).getCell(1).getRawValue());
            assertEquals("69.75", summary.getRow(6).getCell(1).getRawValue());
            assertEquals("0.30", summary.getRow(7).getCell(1).getRawValue());
            assertEquals("1.000000000000", summary.getRow(14).getCell(2).getRawValue());
            assertEquals(report.status(), summary.getRow(9).getCell(1).getStringCellValue());
            var ledger = workbook.getSheetAt(1);
            assertTrue(ledger.isRightToLeft());
            assertTrue(ledger.getPaneInformation().isFreezePane());
            assertEquals("A1:E3", ledger.getCTWorksheet().getAutoFilter().getRef());
            assertEquals(2, ledger.getLastRowNum());
            assertEquals("ILS", ledger.getRow(1).getCell(2).getStringCellValue());
            assertEquals("80.00", ledger.getRow(1).getCell(3).getRawValue());
        }

        Path pdf = folder.resolve("report.pdf");
        reports.export(plan.id(), Language.ARABIC, BudgetReportService.Format.PDF, pdf);
        String contents = Files.readString(pdf, StandardCharsets.ISO_8859_1);
        assertTrue(contents.startsWith("%PDF-1.4"));
        assertTrue(contents.contains("/DeviceRGB"));
        assertTrue(contents.contains("/ActualText"));
        assertTrue(contents.endsWith("%%EOF\n"));
    }

    @Test
    void emptyPlanOmitsCategoryChartAndKeepsTheFullBudget() throws Exception {
        var plan = plan("No purchases", END);
        Path excel = folder.resolve("empty.xlsx");
        reports.export(plan.id(), Language.ENGLISH, BudgetReportService.Format.EXCEL, excel);
        try (var workbook = new XSSFWorkbook(Files.newInputStream(excel))) {
            var sheet = workbook.getSheetAt(0);
            assertEquals(1, sheet.getDrawingPatriarch().getCharts().size());
            assertEquals("0.00", sheet.getRow(5).getCell(1).getRawValue());
            assertEquals("100.00", sheet.getRow(6).getCell(1).getRawValue());
            assertEquals("No spending to chart.", sheet.getRow(14).getCell(0).getStringCellValue());
        }
    }

    @Test
    void missingRatesFlagPartialTotalsInBothFormatsAndKeepTheOriginalTransaction() throws Exception {
        var plan = plan("Mixed currencies", END);
        add(plan, START, 1_000, "RUB", "Coffee");
        Path excel = folder.resolve("partial.xlsx");
        reports.export(plan.id(), Language.ENGLISH, BudgetReportService.Format.EXCEL, excel);
        try (var workbook = new XSSFWorkbook(Files.newInputStream(excel))) {
            var sheet = workbook.getSheetAt(0);
            assertEquals("Partial totals", sheet.getRow(9).getCell(1).getStringCellValue());
            assertTrue(sheet.getRow(11).getCell(0).getStringCellValue().contains("RUB"));
            assertEquals("Coffee", workbook.getSheetAt(1).getRow(1).getCell(4).getStringCellValue());
        }
        String pdf = exportPdf(plan);
        assertTrue(pdf.contains(actualText("Partial totals")));
        assertTrue(pdf.contains(actualText("Coffee")));
    }

    @Test
    void continuedPdfPagesRepeatTheLedgerHeadingAndKeepEveryTransaction() throws Exception {
        var plan = plan("Travel", END);
        for (int i = 0; i < 32; i++) {
            add(plan, START, 500, "USD", "Receipt " + i);
        }
        String pdf = exportPdf(plan);
        assertTrue(pdf.contains(actualText("Page 2")));
        String heading = actualText("Transactions (32)");
        assertTrue(pdf.indexOf(heading) < pdf.lastIndexOf(heading));
        assertTrue(pdf.contains(actualText("Limit exceeded")));
        assertTrue(pdf.contains(actualText("-$60.00")));
        for (int i = 0; i < 32; i++) {
            assertTrue(pdf.contains(actualText("Receipt " + i)));
        }
    }

    private String exportPdf(BudgetPlan plan) throws Exception {
        Path file = folder.resolve("statement.pdf");
        reports.export(plan.id(), Language.ENGLISH, BudgetReportService.Format.PDF, file);
        return Files.readString(file, StandardCharsets.ISO_8859_1);
    }

    private static String actualText(String line) {
        return "/ActualText <FEFF" + HexFormat.of().formatHex(line.getBytes(StandardCharsets.UTF_16BE)) + ">";
    }

    private BudgetPlan plan(String name, LocalDate end) throws Exception {
        return plans.create(name, START, end, "100", SupportedCurrency.USD, Set.of(food));
    }

    private Transaction add(BudgetPlan plan, LocalDate date, long minor, String currency, String note) throws Exception {
        var transaction = Transaction.create(food, TransactionType.EXPENSE, minor, currency, date, note, CLOCK, plan.id());
        transactions.insert(transaction);
        return transaction;
    }
}
