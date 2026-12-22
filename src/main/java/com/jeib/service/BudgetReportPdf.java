package com.jeib.service;

import com.jeib.model.SupportedCurrency;
import com.jeib.service.BudgetReportService.Report;
import com.jeib.service.HistoryPdf.Line;
import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import javax.imageio.ImageIO;

/** A4 statement. Column offsets run from the reading edge, including on Arabic pages. */
final class BudgetReportPdf {
    private static final int MARGIN = 80;
    private static final int WIDTH = HistoryPdf.WIDTH - 2 * MARGIN;
    private static final int BOTTOM = HistoryPdf.HEIGHT - 132;
    private static final Font BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 21);
    private static final Font CAPTION = BODY.deriveFont(19f);
    private static final Font BOLD = BODY.deriveFont(Font.BOLD);
    private static final Font HEADING = BOLD.deriveFont(29f);

    private final HistoryPdf pdf;
    private final Report report;
    private final ReportColors colors;
    private final boolean rtl;
    private final BufferedImage logo;
    private int page;
    private int y;

    private BudgetReportPdf(HistoryPdf pdf, Report report, ReportColors colors) throws IOException {
        this.pdf = pdf;
        this.report = report;
        this.colors = colors;
        rtl = report.language().rightToLeft();
        try (var stream = BudgetReportPdf.class.getResourceAsStream("/com/jeib/ui/logo.png")) {
            logo = ImageIO.read(Objects.requireNonNull(stream));
        }
    }

    static void write(Report report, OutputStream output) throws IOException {
        var colors = new ReportColors();
        try (var pdf = new HistoryPdf(output, report.language().rightToLeft(), colors)) {
            var statement = new BudgetReportPdf(pdf, report, colors);
            statement.startPage();
            statement.summary();
            statement.categories();
            statement.transactions();
        }
    }

    private void startPage() throws IOException {
        if (page++ > 0) {
            pdf.nextPage();
        }
        var g = pdf.graphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(logo, x(0, 48), 62, 48, 48, null);
        text("Jeib", HEADING, "text-primary", 62, 66, 160, false);
        text(report.t("Budget report"), BOLD, "text-secondary", 240, 72, WIDTH - 240, true);
        rule(132);
        rule(BOTTOM + 31);
        text(report.period(), CAPTION, "text-secondary", 0, BOTTOM + 51, 745, false);
        text(report.t("Page {0}", page), CAPTION, "text-secondary", 760, BOTTOM + 51, WIDTH - 760, true);
        y = 158;
        y += text(report.plan().name(), page == 1 ? BOLD.deriveFont(46f) : HEADING,
                "text-primary", 0, y, WIDTH, false);
    }

    private void summary() {
        var summary = report.summary();
        y += 6;
        y += text(report.period(), BODY, "text-secondary", 0, y, WIDTH, false) + 32;
        rectangle(0, y, WIDTH, 130, 16, colors.get("bg-app"));
        metric(0, report.t("Budget limit"), report.plan().limitMinor());
        metric(1, report.t("Total spent"), summary.spentMinor());
        metric(2, report.t("Remaining"), summary.remainingMinor());
        y += 154;

        pdf.graphics().setColor(colors.status(report));
        draw(pdf.lines(report.status(), BOLD, 500, rtl), 0, y, 500, false);
        String percent = summary.percentUsed() + "%";
        text(report.t("{0} used", rtl ? "\u202A" + percent + "\u202C" : percent),
                BOLD, "text-primary", 510, y, WIDTH - 510, true);
        y += 42;
        bar(0, y, WIDTH, 15, BigDecimal.valueOf(summary.spentMinor())
                .divide(BigDecimal.valueOf(report.plan().limitMinor()), 12, RoundingMode.HALF_UP),
                colors.get("primary"));
        y += 34;
        if (!summary.missingRates().isEmpty()) {
            y += text(report.t("Some spending is missing exchange rates: {0}.", report.missingRates()),
                    BOLD, "warning-text", 0, y, WIDTH, false) + 6;
        }
        y += text(report.t("Totals use the exchange rates saved at export."), CAPTION,
                "text-secondary", 0, y, WIDTH, false);
    }

    private void metric(int column, String label, long minor) {
        int start = WIDTH * column / 3 + 22;
        int width = WIDTH / 3 - 44;
        if (column > 0) {
            rectangle(start - 22, y + 24, 2, 82, 0, colors.get("border"));
        }
        text(label, CAPTION, "text-secondary", start, y + 22, width, false);
        String value = report.amount(minor, report.plan().currency());
        number(value, BOLD.deriveFont(34f), minor < 0 ? "danger-text" : "text-primary", start, y + 58, width, false);
    }

    private void categories() throws IOException {
        var spending = report.spending();
        if (spending.isEmpty()) {
            section(report.t("Spending by category"));
            y += text(report.summary().missingRates().isEmpty() ? report.t("No spending to chart.")
                    : report.t("No converted spending to show."), BODY, "text-secondary", 0, y, WIDTH, false);
            return;
        }
        boolean first = true;
        for (var entry : spending) {
            var category = entry.category();
            var name = pdf.lines(category.name(), BODY, 325, rtl);
            int height = Math.max(50, height(name) + 18);
            if (first || y + height > BOTTOM) {
                if (y + height + 122 > BOTTOM) {
                    startPage();
                }
                section(report.t("Spending by category"));
                tableHead();
                text(report.t("Category"), CAPTION, "text-secondary", 16, y + 9, 325, false);
                text(report.t("Share"), CAPTION, "text-secondary", 565, y + 9, 174, true);
                amountHeading();
                first = false;
            }
            BigDecimal share = report.share(entry.spentMinor());
            BigDecimal percent = share.movePointRight(2).setScale(1, RoundingMode.HALF_UP);
            String percentage = percent.signum() == 0 ? "<0.1%" : percent.toPlainString() + "%";
            pdf.graphics().setColor(colors.get("text-primary"));
            draw(name, 16, y + 10, 325, false);
            bar(355, y + 18, 268, 12, share, colors.category(category.colorIndex()));
            number(percentage, BODY, "text-secondary", 635, y + 10, 104, true);
            amount(report.amount(entry.spentMinor(), report.plan().currency()));
            y += height;
            rule(y);
        }
    }

    private void transactions() throws IOException {
        if (report.transactions().isEmpty()) {
            section(report.t("Transactions"));
            text(report.t("No transactions in {0}.", report.period()), BODY, "text-secondary", 0, y, WIDTH, false);
            return;
        }
        boolean first = true;
        for (var transaction : report.transactions()) {
            var date = pdf.lines(report.date(transaction.occurredOn()), CAPTION, 185, rtl);
            var category = pdf.lines(report.category(transaction), BODY, 214, rtl);
            String note = Objects.toString(transaction.note(), "").replaceAll("\\R+", " ").strip();
            var notes = pdf.lines(note, CAPTION, 327, rtl);
            int height = Math.max(54, 22 + Math.max(height(date), Math.max(height(category), height(notes))));
            if (first || y + height > BOTTOM) {
                if (y + height + 122 > BOTTOM) {
                    startPage();
                }
                section(report.t("Transactions ({0})", report.transactions().size()));
                tableHead();
                text(report.t("Date"), CAPTION, "text-secondary", 16, y + 9, 185, false);
                text(report.t("Category"), CAPTION, "text-secondary", 218, y + 9, 214, false);
                text(report.t("Note"), CAPTION, "text-secondary", 448, y + 9, 327, false);
                amountHeading();
                first = false;
            }
            pdf.graphics().setColor(colors.get("text-secondary"));
            draw(date, 16, y + 13, 185, false);
            draw(notes, 448, y + 13, 327, false);
            pdf.graphics().setColor(colors.get("text-primary"));
            draw(category, 218, y + 11, 214, false);
            amount(report.amount(transaction.amountMinor(), SupportedCurrency.valueOf(transaction.currency())));
            y += height;
            rule(y);
        }
    }

    private void section(String title) throws IOException {
        if (y + 145 > BOTTOM) {
            startPage();
        }
        y += 32;
        text(title, HEADING, "text-primary", 0, y, WIDTH, false);
        y += 48;
    }

    private void tableHead() {
        rectangle(0, y, WIDTH, 42, 6, colors.get("bg-surface-alt"));
    }

    private void amountHeading() {
        text(report.t("Amount"), CAPTION, "text-secondary", 790, y + 9, 224, true);
        y += 42;
    }

    private void amount(String value) {
        number(value, BOLD, "text-primary", 790, y + 10, 224, true);
    }

    private void bar(int start, int top, int width, int height, BigDecimal share, Color color) {
        rectangle(start, top, width, height, height, colors.get("bg-surface-alt"));
        if (share.signum() > 0) {
            int fill = share.min(BigDecimal.ONE).multiply(BigDecimal.valueOf(width))
                    .setScale(0, RoundingMode.HALF_UP).intValueExact();
            rectangle(start, top, Math.max(2, fill), height, height, color);
        }
    }

    private void rule(int top) {
        rectangle(0, top, WIDTH, 2, 0, colors.get("border"));
    }

    private void rectangle(int start, int top, int width, int height, int radius, Color color) {
        pdf.graphics().setColor(color);
        pdf.graphics().fillRoundRect(x(start, width), top, width, height, radius, radius);
    }

    private int x(int start, int width) {
        return MARGIN + (rtl ? WIDTH - start - width : start);
    }

    private int text(String text, Font font, String color, int start, int top, int width, boolean end) {
        var lines = pdf.lines(text, font, width, rtl);
        pdf.graphics().setColor(colors.get(color));
        draw(lines, start, top, width, end);
        return height(lines);
    }

    private void number(String value, Font font, String color, int start, int top, int width, boolean end) {
        while (pdf.graphics().getFontMetrics(font).stringWidth(value) > width && font.getSize() > 14) {
            font = font.deriveFont(font.getSize2D() - 1);
        }
        pdf.graphics().setColor(colors.get(color));
        draw(pdf.lines(value, font, width, false), start, top, width, end);
    }

    private void draw(List<Line> lines, int start, int top, int width, boolean end) {
        for (var line : lines) {
            pdf.draw(line, x(start, width), top, width, rtl != end);
            top += (int) Math.ceil(line.height());
        }
    }

    private static int height(List<Line> lines) {
        return lines.stream().mapToInt(line -> (int) Math.ceil(line.height())).sum();
    }
}
