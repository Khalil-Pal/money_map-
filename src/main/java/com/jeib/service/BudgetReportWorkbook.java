package com.jeib.service;

import com.jeib.model.LimitRules;
import com.jeib.service.BudgetReportService.Report;
import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import org.apache.poi.common.usermodel.fonts.FontGroup;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.PaperSize;
import org.apache.poi.ss.usermodel.ReadingOrder;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xddf.usermodel.XDDFColor;
import org.apache.poi.xddf.usermodel.XDDFLineProperties;
import org.apache.poi.xddf.usermodel.XDDFNoFillProperties;
import org.apache.poi.xddf.usermodel.XDDFSolidFillProperties;
import org.apache.poi.xddf.usermodel.chart.AxisCrossBetween;
import org.apache.poi.xddf.usermodel.chart.AxisCrosses;
import org.apache.poi.xddf.usermodel.chart.AxisOrientation;
import org.apache.poi.xddf.usermodel.chart.AxisPosition;
import org.apache.poi.xddf.usermodel.chart.AxisTickLabelPosition;
import org.apache.poi.xddf.usermodel.chart.AxisTickMark;
import org.apache.poi.xddf.usermodel.chart.BarDirection;
import org.apache.poi.xddf.usermodel.chart.BarGrouping;
import org.apache.poi.xddf.usermodel.chart.ChartTypes;
import org.apache.poi.xddf.usermodel.chart.LegendPosition;
import org.apache.poi.xddf.usermodel.chart.XDDFBarChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFChartData;
import org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory;
import org.apache.poi.xddf.usermodel.chart.XDDFDoughnutChartData;
import org.apache.poi.xddf.usermodel.text.XDDFFont;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFChart;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCalcMode;

final class BudgetReportWorkbook {
    private static final int FIRST_SPENDING_ROW = 14; // Excel row 15
    private static final int CHARTED_CATEGORIES = 12;
    private static final String FONT = "Segoe UI";
    private static final String MONEY = "#,##0.00;[Red]-#,##0.00;0.00";

    private final XSSFWorkbook workbook;
    private final Report report;
    private final ReportColors colors;
    private final boolean rtl;
    private final HorizontalAlignment leading;
    private final HorizontalAlignment trailing;
    private final XSSFCellStyle heading;
    private final XSSFCellStyle band;
    private final XSSFCellStyle caption;
    private final XSSFCellStyle[] text = new XSSFCellStyle[2];
    private final XSSFCellStyle[] money = new XSSFCellStyle[2];
    private final XSSFCellStyle[] share = new XSSFCellStyle[2];
    private final XSSFCellStyle[] date = new XSSFCellStyle[2];
    private final XSSFCellStyle[] code = new XSSFCellStyle[2];

    private BudgetReportWorkbook(XSSFWorkbook workbook, Report report) throws IOException {
        this.workbook = workbook;
        this.report = report;
        colors = new ReportColors();
        rtl = report.language().rightToLeft();
        leading = rtl ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT;
        trailing = rtl ? HorizontalAlignment.LEFT : HorizontalAlignment.RIGHT;
        heading = style(10, true, "text-primary", "bg-surface-alt", HorizontalAlignment.CENTER);
        band = style(10, true, "bg-surface", "text-primary", leading);
        caption = style(10, false, "text-secondary", null, leading);
        for (int i = 0; i < 2; i++) {
            String fill = i == 0 ? "bg-surface" : "bg-app";
            text[i] = style(10, false, "text-primary", fill, leading);
            text[i].setWrapText(true);
            money[i] = numeric(fill, MONEY);
            share[i] = numeric(fill, "[>=0.001]0.0%;[>0]\"<0.1%\";0.0%");
            date[i] = style(10, false, "text-secondary", fill, HorizontalAlignment.CENTER);
            date[i].setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
            date[i].setReadingOrder(ReadingOrder.LEFT_TO_RIGHT);
            code[i] = style(10, false, "text-secondary", fill, HorizontalAlignment.CENTER);
            code[i].setReadingOrder(ReadingOrder.LEFT_TO_RIGHT);
        }
    }

    static void write(Report report, OutputStream output) throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var writer = new BudgetReportWorkbook(workbook, report);
            writer.summary();
            writer.ledger();
            var calculation = workbook.getCTWorkbook().addNewCalcPr();
            calculation.setCalcMode(STCalcMode.AUTO_NO_TABLE);
            calculation.setIterate(true);
            calculation.setIterateCount(100);
            calculation.setIterateDelta(0.001);
            workbook.write(output);
        }
    }

    private void summary() {
        var sheet = sheet(report.t("Budget report"), "primary", 32, 23, 14, 3, 24, 20, 20);
        var title = titleStyle("text-primary", leading);
        title.setShrinkToFit(true);
        var brand = titleStyle("primary-text", trailing);
        var name = row(sheet, 1, 31);
        span(name, 0, 5, report.plan().name(), title);
        for (int i = 1; i <= 5; i++) {
            name.createCell(i).setCellStyle(title);
        }
        put(name, 6, "Jeib", brand);
        var period = row(sheet, 2, 24);
        span(period, 0, 2, report.period(), caption);
        span(period, 4, 6, report.t("Budget report"), style(10, false, "text-secondary", null, trailing));

        String currency = report.plan().currency().name();
        var summary = report.summary();
        var spending = report.spending();
        span(row(sheet, 3, 24), 0, 6, report.t("{0} ({1})", report.t("Budget vs. spending"), currency), band);
        var amount = numeric("bg-app", MONEY);
        metric(sheet, 4, report.t("Budget limit"), amount, null, BigDecimal.valueOf(report.plan().limitMinor(), 2));
        String total = spending.isEmpty() ? null : "SUM(B" + (FIRST_SPENDING_ROW + 1)
                + ":B" + (FIRST_SPENDING_ROW + spending.size()) + ")";
        metric(sheet, 5, report.t("Total spent"), amount, total, BigDecimal.valueOf(summary.spentMinor(), 2));
        metric(sheet, 6, report.t("Remaining"), amount, "B5-B6", BigDecimal.valueOf(summary.remainingMinor(), 2));
        metric(sheet, 7, report.t("Budget used"), numeric("bg-app", "0%"),
                percentage("ROUNDDOWN(B6/B5,2)"), BigDecimal.valueOf(summary.percentUsed(), 2));
        metric(sheet, 8, report.t("Transactions"), numeric("bg-app", "#,##0"), null,
                BigDecimal.valueOf(report.transactions().size()));
        status(sheet);
        span(row(sheet, 10, 23), 0, 6, report.t("Totals use the exchange rates saved at export."), caption);
        if (!summary.missingRates().isEmpty()) {
            var warning = style(10, true, "warning-text", "warning-tint", leading);
            span(row(sheet, 11, 24), 0, 6, report.t("Some spending is missing exchange rates: {0}.",
                    report.missingRates()), warning);
        } else {
            row(sheet, 11, 6);
        }

        String categoryTitle = report.t("Spending by category");
        var section = row(sheet, 12, 24);
        span(section, 0, 6, report.t("{0} ({1})", categoryTitle, currency), band);
        headings(row(sheet, 13, 23), report.t("Category"), report.t("Amount"), report.t("Share"));
        int index = FIRST_SPENDING_ROW;
        for (var entry : spending) {
            int stripe = (index - FIRST_SPENDING_ROW) % 2;
            String nameText = entry.category().name();
            var line = row(sheet, index, lineHeight(nameText, 26));
            put(line, 0, nameText, text[stripe]);
            decimal(line, 1, money[stripe], null, BigDecimal.valueOf(entry.spentMinor(), 2));
            decimal(line, 2, share[stripe], percentage("B" + (index + 1) + "/B$6"),
                    report.share(entry.spentMinor()));
            index++;
        }
        chart(sheet, report.t("Budget vs. spending"), 4, 4, 10,
                List.of(colors.get("border-strong"), colors.get("primary")), false);
        if (spending.isEmpty()) {
            span(row(sheet, index, 26), 0, 6, summary.missingRates().isEmpty()
                    ? report.t("No spending to chart.") : report.t("No converted spending to show."), caption);
            return;
        }

        // A ring needs every slice. Use ranked bars when a legend would overflow or omit categories.
        boolean ring = spending.size() <= 7 && spending.stream().allMatch(row -> row.category().name().length() <= 20);
        var shown = spending.stream().limit(CHARTED_CATEGORIES).toList();
        boolean topOnly = shown.size() < spending.size();
        if (spending.size() > 10) {
            // More vertical space keeps the whole ranked chart on the first printed page.
            sheet.getPrintSetup().setLandscape(false);
            sheet.setRepeatingRows(CellRangeAddress.valueOf("13:14"));
        }
        int top = topOnly ? 14 : 13;
        if (topOnly) {
            span(sheet.getRow(13), 4, 6, report.t("Top spending categories"), heading);
        }
        int bottom = top + Math.max(8, shown.size() + 1);
        while (index < bottom) {
            row(sheet, index++, 21);
        }
        chart(sheet, categoryTitle, FIRST_SPENDING_ROW, top, bottom,
                shown.stream().map(entry -> colors.category(entry.category().colorIndex())).toList(), ring);
    }

    private String percentage(String formula) {
        return "IFERROR(" + formula + ",\"" + report.t("n.a.") + "\")";
    }

    private void metric(XSSFSheet sheet, int index, String label, XSSFCellStyle format,
                        String formula, BigDecimal value) {
        var row = row(sheet, index, 23);
        put(row, 0, label, text[1]);
        sheet.addMergedRegion(new CellRangeAddress(index, index, 1, 2));
        decimal(row, 1, format, formula, value);
    }

    private void status(XSSFSheet sheet) {
        var row = row(sheet, 9, 23);
        put(row, 0, report.t("Status"), text[1]);
        if (!report.summary().missingRates().isEmpty()) {
            span(row, 1, 2, report.status(), style(10, true, "warning-text", "warning-tint", trailing));
            return;
        }
        var status = span(row, 1, 2, report.status(), style(10, true, "text-primary", "bg-app", trailing));
        String warning = LimitRules.WARNING_PERCENT + "%";
        status.setCellFormula("IF(B5<=0,\"" + report.t("No limit") + "\",IF(B8>=100%,\""
                + report.t("Limit exceeded") + "\",IF(B8>=" + warning + ",\"" + report.t("Near limit")
                + "\",\"" + report.t("Within limit") + "\")))");
        status.setCellValue(report.status());
        var formatting = sheet.getSheetConditionalFormatting();
        var range = new CellRangeAddress[] {CellRangeAddress.valueOf("B10:C10")};
        var over = formatting.createConditionalFormattingRule("AND($B$5>0,$B$8>=100%)");
        over.createFontFormatting().setFontColor(excelColor(colors.get("danger-text")));
        var near = formatting.createConditionalFormattingRule("AND($B$8>=" + warning + ",$B$8<100%)");
        near.createFontFormatting().setFontColor(excelColor(colors.get("warning-text")));
        var ok = formatting.createConditionalFormattingRule("$B$8<" + warning);
        ok.createFontFormatting().setFontColor(excelColor(colors.get("success")));
        formatting.addConditionalFormatting(range, new ConditionalFormattingRule[]{over, near, ok});
    }

    private void ledger() {
        var sheet = sheet(report.t("Transactions"), "border-strong", 18, 30, 18, 22, 53);
        var labels = row(sheet, 0, 27);
        var header = style(10, true, "bg-surface", "text-primary", HorizontalAlignment.CENTER);
        String[] fields = {report.t("Date"), report.t("Category"), report.t("Currency"), report.t("Amount"), report.t("Note")};
        for (int i = 0; i < fields.length; i++) {
            put(labels, i, fields[i], header);
        }
        sheet.createFreezePane(0, 1);
        sheet.setRepeatingRows(CellRangeAddress.valueOf("1:1"));
        int index = 1;
        for (var transaction : report.transactions()) {
            int stripe = (index - 1) % 2;
            String category = report.category(transaction);
            String note = Objects.toString(transaction.note(), "");
            var line = row(sheet, index++, Math.max(lineHeight(category, 24), lineHeight(note, 43)));
            var transactionDate = line.createCell(0);
            transactionDate.setCellValue(transaction.occurredOn());
            transactionDate.setCellStyle(date[stripe]);
            put(line, 1, category, text[stripe]);
            put(line, 2, transaction.currency(), code[stripe]);
            decimal(line, 3, money[stripe], null, BigDecimal.valueOf(transaction.amountMinor(), 2));
            put(line, 4, note, text[stripe]);
        }
        if (index == 1) {
            span(row(sheet, 1, 26), 0, 4, report.t("No transactions in {0}.", report.period()), caption);
        } else {
            sheet.setAutoFilter(new CellRangeAddress(0, index - 1, 0, 4));
        }
    }

    private XSSFSheet sheet(String name, String tabColor, int... widths) {
        var sheet = workbook.createSheet(name);
        sheet.setRightToLeft(rtl);
        sheet.setDisplayGridlines(false);
        sheet.setTabColor(excelColor(colors.get(tabColor)));
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
        sheet.setFitToPage(true);
        sheet.setHorizontallyCenter(true);
        var setup = sheet.getPrintSetup();
        setup.setPaperSize(PaperSize.A4_PAPER);
        setup.setLandscape(true);
        setup.setFitWidth((short) 1);
        setup.setFitHeight((short) 0);
        for (var margin : List.of(PageMargin.LEFT, PageMargin.RIGHT, PageMargin.TOP, PageMargin.BOTTOM)) {
            sheet.setMargin(margin, 0.25);
        }
        return sheet;
    }

    private void chart(XSSFSheet sheet, String name, int first, int top, int bottom, List<Color> fills, boolean ring) {
        var drawing = sheet.createDrawingPatriarch();
        var chart = drawing.createChart(drawing.createAnchor(0, 0, 0, 0, 4, top, 7, bottom));
        chart.setAutoTitleDeleted(true);
        chart.getCTChartSpace().addNewRoundedCorners().setVal(false);
        chart.getCTChartSpace().addNewSpPr().addNewLn().addNewNoFill();
        XDDFChartData data;
        if (ring) {
            var doughnut = (XDDFDoughnutChartData) chart.createData(ChartTypes.DOUGHNUT, null, null);
            doughnut.setHoleSize(65);
            var legend = chart.getOrAddLegend();
            legend.setPosition(rtl ? LegendPosition.LEFT : LegendPosition.RIGHT);
            legend.setOverlay(false);
            data = doughnut;
        } else {
            data = bars(chart, first == FIRST_SPENDING_ROW);
        }
        int last = first + fills.size() - 1;
        var series = data.addSeries(
                XDDFDataSourcesFactory.fromStringCellRange(sheet, new CellRangeAddress(first, last, 0, 0)),
                XDDFDataSourcesFactory.fromNumericCellRange(sheet, new CellRangeAddress(first, last, 1, 1)));
        series.setTitle(name);
        for (int index = 0; index < fills.size(); index++) {
            series.getDataPoint(index).setFillProperties(chartFill(fills.get(index)));
        }
        chart.plot(data);
    }

    private XDDFBarChartData bars(XSSFChart chart, boolean categories) {
        var labels = chart.createCategoryAxis(AxisPosition.LEFT);
        var values = chart.createValueAxis(AxisPosition.BOTTOM);
        labels.setOrientation(AxisOrientation.MAX_MIN);
        values.setCrosses(AxisCrosses.MAX);
        values.setCrossBetween(AxisCrossBetween.BETWEEN);
        values.setMinimum(0);
        // Category amounts are printed beside the chart. Long names leave little room for tick labels.
        if (categories) {
            values.setTickLabelPosition(AxisTickLabelPosition.NONE);
        } else {
            long maximum = Math.max(report.plan().limitMinor(), report.summary().spentMinor());
            values.setNumberFormat(maximum < 1_000 ? "#,##0.00" : "#,##0");
            chart.getCTChart().getPlotArea().getValAxArray(0).getNumFmt().setSourceLinked(false);
        }
        for (var axis : List.of(labels, values)) {
            axis.setMajorTickMark(AxisTickMark.NONE);
            axis.setMinorTickMark(AxisTickMark.NONE);
            axis.getOrAddShapeProperties().setLineProperties(new XDDFLineProperties(new XDDFNoFillProperties()));
            var properties = axis.getOrAddTextProperties();
            properties.setFonts(new XDDFFont[]{new XDDFFont(FontGroup.LATIN, FONT, null, null, null)});
            properties.setFontSize(10.0);
            properties.setFillProperties(chartFill(colors.get("text-secondary")));
        }
        var bars = (XDDFBarChartData) chart.createData(ChartTypes.BAR, labels, values);
        bars.setBarDirection(BarDirection.BAR);
        bars.setBarGrouping(BarGrouping.CLUSTERED);
        bars.setGapWidth(95);
        return bars;
    }

    private static int lineHeight(String text, int width) {
        int lines = text.lines().mapToInt(line -> Math.max(1, (line.length() + width - 1) / width)).sum();
        return Math.min(400, 7 + 15 * Math.max(1, lines));
    }

    private static XSSFRow row(XSSFSheet sheet, int index, int height) {
        var row = sheet.createRow(index);
        row.setHeightInPoints(height);
        return row;
    }

    /** Keep the exact decimal in the saved cell, including the cached value for offline readers. */
    private static void decimal(XSSFRow row, int index, XSSFCellStyle style, String formula, BigDecimal value) {
        var cell = row.createCell(index);
        cell.setCellStyle(style);
        if (formula != null) {
            cell.setCellFormula(formula);
        }
        cell.getCTCell().setT(STCellType.N);
        cell.getCTCell().setV(value.toPlainString());
    }

    private void headings(XSSFRow row, String... labels) {
        for (int i = 0; i < labels.length; i++) {
            put(row, i, labels[i], heading);
        }
    }

    private static XSSFCell span(XSSFRow row, int first, int last, String value, XSSFCellStyle style) {
        row.getSheet().addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), first, last));
        return put(row, first, value, style);
    }

    private static XSSFCell put(XSSFRow row, int index, String value, XSSFCellStyle style) {
        var cell = row.createCell(index);
        cell.setCellValue(value);
        cell.setCellStyle(style);
        return cell;
    }

    private XSSFCellStyle numeric(String fill, String format) {
        var style = style(10, true, "text-primary", fill, HorizontalAlignment.RIGHT);
        style.setReadingOrder(ReadingOrder.LEFT_TO_RIGHT);
        style.setDataFormat(workbook.createDataFormat().getFormat(format));
        return style;
    }

    private XSSFCellStyle titleStyle(String ink, HorizontalAlignment alignment) {
        var style = style(14, true, ink, null, alignment);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBottomBorderColor(excelColor(colors.get("primary")));
        return style;
    }

    private XSSFCellStyle style(int size, boolean bold, String ink, String fill, HorizontalAlignment alignment) {
        var style = workbook.createCellStyle();
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setAlignment(alignment);
        if (alignment != HorizontalAlignment.CENTER) {
            style.setIndention((short) 1);
        }
        if (rtl) {
            style.setReadingOrder(ReadingOrder.RIGHT_TO_LEFT);
        }
        var font = workbook.createFont();
        font.setFontName(FONT);
        font.setFontHeightInPoints((short) size);
        font.setBold(bold);
        font.setColor(excelColor(colors.get(ink)));
        style.setFont(font);
        if (fill != null) {
            style.setFillForegroundColor(excelColor(colors.get(fill)));
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        return style;
    }

    private static XSSFColor excelColor(Color color) {
        return new XSSFColor(rgb(color));
    }

    private static XDDFSolidFillProperties chartFill(Color color) {
        return new XDDFSolidFillProperties(XDDFColor.from(rgb(color)));
    }

    private static byte[] rgb(Color color) {
        return new byte[] {(byte) color.getRed(), (byte) color.getGreen(), (byte) color.getBlue()};
    }
}
