import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Paints monthly marketplace commission totals without a chart dependency. */
final class MarketplaceEarningsChart extends JPanel {
    private static final DateTimeFormatter PERIOD_FORMAT =
            DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DecimalFormat VALUE_FORMAT = new DecimalFormat("0.##");
    private List<ReportService.DayTotal> days = List.of();

    MarketplaceEarningsChart() {
        setOpaque(true);
        setBackground(LegacyUiStyle.SURFACE);
        setPreferredSize(new java.awt.Dimension(850, 250));
    }

    void setDays(List<ReportService.DayTotal> updated) {
        days = List.copyOf(updated);
        setPreferredSize(new java.awt.Dimension(850, 250));
        revalidate();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            if (days.isEmpty()) {
                drawEmpty(g);
                return;
            }
            drawBars(g);
        } finally {
            g.dispose();
        }
    }

    private void drawEmpty(Graphics2D g) {
        String text = "No paid earnings in the selected date range.";
        g.setColor(LegacyUiStyle.MUTED);
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(text, Math.max(12, (getWidth() - metrics.stringWidth(text)) / 2),
                getHeight() / 2);
    }

    private void drawBars(Graphics2D g) {
        int left = 84;
        int right = 18;
        int top = 16;
        int bottom = getHeight() - 42;
        int plotWidth = Math.max(1, getWidth() - left - right);
        int plotHeight = Math.max(1, bottom - top);
        BigDecimal max = days.stream().map(ReportService.DayTotal::amount)
                .max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        if (max.signum() == 0) {
            max = BigDecimal.ONE;
        }
        g.setStroke(new BasicStroke(1f));
        g.setFont(getFont().deriveFont(11f));
        FontMetrics metrics = g.getFontMetrics();
        for (int tick = 0; tick <= 4; tick++) {
            double fraction = tick / 4.0;
            int y = bottom - (int) (plotHeight * fraction);
            BigDecimal amount = max.multiply(BigDecimal.valueOf(fraction));
            String label = "Rs. " + VALUE_FORMAT.format(amount);
            g.setColor(new Color(68, 84, 76));
            g.drawLine(left, y, left + plotWidth, y);
            g.setColor(LegacyUiStyle.MUTED);
            g.drawString(label, left - metrics.stringWidth(label) - 8, y + 4);
        }
        double step = (double) plotWidth / days.size();
        int barWidth = Math.max(6, (int) Math.min(18, step * 0.62));
        for (int index = 0; index < days.size(); index++) {
            ReportService.DayTotal day = days.get(index);
            double ratio = day.amount().doubleValue() / max.doubleValue();
            int barHeight = (int) Math.round(plotHeight * ratio);
            int x = left + (int) Math.round(step * index + (step - barWidth) / 2);
            int y = bottom - barHeight;
            g.setColor(LegacyUiStyle.GREEN_LIGHT);
            g.fill(new RoundRectangle2D.Double(x, y, barWidth, Math.max(2, barHeight), 8, 8));
            if (index % 5 == 0 || index == days.size() - 1) {
                g.setColor(LegacyUiStyle.MUTED);
                String label = day.date().format(PERIOD_FORMAT);
                int labelWidth = metrics.stringWidth(label);
                g.drawString(label, x + (barWidth - labelWidth) / 2, bottom + 22);
            }
        }
    }
}
