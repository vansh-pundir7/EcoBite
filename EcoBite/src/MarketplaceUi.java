import javax.swing.*;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Shares simple tables, guarded actions, receipts, and CSV export across marketplace screens. */
final class MarketplaceUi {
    private MarketplaceUi() {
    }

    /** Creates a read-only table model. */
    static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    /** Creates a styled table with caller-selected widths. */
    static JTable table(DefaultTableModel model, int... widths) {
        JTable table = new JTable(model);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        for (int index = 0; index < widths.length; index++) {
            table.getColumnModel().getColumn(index).setPreferredWidth(widths[index]);
        }
        return table;
    }

    /** Shows a friendly empty message until rows are loaded. */
    static JPanel tablePanel(JTable table, String emptyMessage) {
        CardLayout cards = new CardLayout();
        JPanel panel = new JPanel(cards);
        JLabel empty = new JLabel(emptyMessage, SwingConstants.CENTER);
        empty.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(empty);
        panel.add(new JScrollPane(table), "table");
        panel.add(empty, "empty");
        Runnable update = () -> cards.show(panel,
                table.getRowCount() == 0 ? "empty" : "table");
        table.getModel().addTableModelListener(event -> {
            if (event.getType() == TableModelEvent.INSERT
                    || event.getType() == TableModelEvent.DELETE
                    || event.getType() == TableModelEvent.UPDATE) {
                update.run();
            }
        });
        update.run();
        return panel;
    }

    /** Creates a horizontally scrollable strip of role actions. */
    static JScrollPane actionStrip(JButton... buttons) {
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.CENTER, 7, 5));
        for (JButton button : buttons) {
            actions.add(button);
        }
        JScrollPane scroll = new JScrollPane(actions,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setPreferredSize(new Dimension(0, 60));
        scroll.getHorizontalScrollBar().setUnitIncrement(24);
        return scroll;
    }

    /** Creates a themed marketplace action button. */
    static RoundedButton button(String text, String variant) {
        RoundedButton button = new RoundedButton(text);
        if (variant != null) {
            LegacyUiStyle.setButtonStyle(button, variant);
        }
        return button;
    }

    /** Converts a deal status into a useful action cue for the signed-in party. */
    static String statusText(String status, String role) {
        return switch (status) {
            case "WAITING_NGO" -> "NGO".equals(role) ? "Your turn - respond" : "Waiting for NGO";
            case "WAITING_DONOR" -> "DONOR".equals(role)
                    ? "Your turn - respond" : "Waiting for donor";
            case "ACCEPTED" -> "NGO".equals(role) ? "Ready to pay" : "Waiting for NGO";
            case "PAYMENT_PENDING" -> "DONOR".equals(role)
                    ? "Your turn - respond" : "Waiting for donor";
            case "PAID" -> "Paid";
            case "REJECTED" -> "Declined";
            case "CANCELLED" -> "Cancelled";
            case "EXPIRED" -> "Expired";
            default -> status;
        };
    }

    /** Confirms a direct purchase at a listing's asking price and creates its deal. */
    static Integer buyNow(JFrame frame, MarketplaceService.Listing listing) throws Exception {
        JTextField quantity = new JTextField(listing.quantity().toPlainString(), 12);
        JPanel fields = new JPanel(new GridLayout(0, 2, 8, 8));
        fields.add(new JLabel("Food"));
        fields.add(new JLabel(listing.name() + " (" + listing.type() + ")"));
        fields.add(new JLabel("Available (KG)"));
        fields.add(new JLabel(listing.quantity().toPlainString()));
        fields.add(new JLabel("Buy quantity (KG)"));
        fields.add(quantity);
        if (JOptionPane.showConfirmDialog(frame, fields, "Buy at Listed Price",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return null;
        }
        BigDecimal amount = new BigDecimal(quantity.getText().trim())
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = amount.multiply(listing.pricePerKg())
                .setScale(2, RoundingMode.HALF_UP);
        if (JOptionPane.showConfirmDialog(frame, "Buy " + amount.toPlainString() + " KG of "
                        + listing.name() + " (" + listing.type() + ") at "
                        + MarketplaceService.money(listing.pricePerKg()) + "/KG? Total: "
                        + MarketplaceService.money(total),
                "Confirm Buy Now", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return null;
        }
        return MarketplaceService.buyNow(listing.id(), quantity.getText());
    }

    /** Runs a screen action after checking its role and reports all failures in a dialog. */
    static void run(JFrame frame, String role, Action action) {
        try {
            requireRole(role);
            action.run();
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ex) {
            JOptionPane.showMessageDialog(frame, ex.getMessage(), "Marketplace",
                    JOptionPane.WARNING_MESSAGE);
        } catch (Exception ex) {
            System.err.println("EcoBite marketplace screen failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(frame,
                    "Marketplace action failed. Check the database connection and try again.",
                    "Marketplace Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Enforces the current screen's role. */
    static void requireRole(String role) {
        switch (role) {
            case "NGO" -> Access.requireNgo();
            case "DONOR" -> Access.requireDonor();
            case "ADMIN" -> Access.requireAdmin();
            default -> throw new IllegalArgumentException("Unknown marketplace role.");
        }
    }

    /** Opens the selected deal's text conversation. */
    static void showThread(JFrame frame, String role, int dealId) throws Exception {
        requireRole(role);
        List<MarketplaceService.OfferMessage> messages = MarketplaceService.messages(dealId);
        StringBuilder text = new StringBuilder();
        DateTimeFormatter format = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");
        for (MarketplaceService.OfferMessage message : messages) {
            text.append(message.createdAt().toLocalDateTime().format(format)).append("  ")
                    .append(message.sender()).append(": ").append(message.message()).append('\n');
        }
        JTextArea conversation = new JTextArea(text.toString(), 16, 54);
        conversation.setEditable(false);
        conversation.setLineWrap(true);
        conversation.setWrapStyleWord(true);
        JOptionPane.showMessageDialog(frame, new JScrollPane(conversation),
                "Bargain #" + dealId + " Conversation", JOptionPane.INFORMATION_MESSAGE);
    }

    /** Creates a plain-text receipt from the signed-in user's deal record. */
    static String receipt(MarketplaceService.Deal deal) {
        return "EcoBite - Demo Marketplace Receipt\n"
                + "Bargain: #" + deal.id() + "\n"
                + "Food: " + deal.foodName() + " (" + deal.type() + ")\n"
                + "NGO: " + deal.ngoName() + "\n"
                + "Donor: " + deal.donorName() + "\n"
                + "Quantity: " + deal.quantity().toPlainString() + " KG\n"
                + "Price: " + MarketplaceService.money(deal.pricePerKg()) + " per KG\n"
                + "Gross total: " + MarketplaceService.money(deal.total()) + "\n"
                + "Commission: " + deal.commissionPercent().toPlainString() + "% ("
                + MarketplaceService.money(deal.adminEarnings()) + ")\n"
                + "Donor proceeds: " + MarketplaceService.money(deal.donorEarnings()) + "\n"
                + "Status: " + deal.status() + "\n"
                + "Created: " + deal.createdAt() + "\n"
                + "Demo record only - no real payment was processed.\n";
    }

    /** Exports headings and rows to a user-selected UTF-8 CSV file. */
    static void exportCsv(JFrame frame, String title, String[] headers,
                          List<String[]> rows) throws IOException {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(title);
        chooser.setSelectedFile(new java.io.File(title.toLowerCase().replace(' ', '-') + ".csv"));
        if (chooser.showSaveDialog(frame) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add(csvRow(headers));
        for (String[] row : rows) {
            lines.add(csvRow(row));
        }
        Files.writeString(chooser.getSelectedFile().toPath(),
                String.join(System.lineSeparator(), lines) + System.lineSeparator(),
                StandardCharsets.UTF_8);
        JOptionPane.showMessageDialog(frame, "CSV exported successfully.",
                "Marketplace Export", JOptionPane.INFORMATION_MESSAGE);
    }

    /** Quotes CSV fields containing commas, quotes, or line breaks. */
    static String csvField(String value) {
        String text = value == null ? "" : value;
        return text.contains(",") || text.contains("\"")
                || text.contains("\n") || text.contains("\r")
                ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }

    /** Joins escaped fields into one CSV row. */
    private static String csvRow(String[] fields) {
        return java.util.Arrays.stream(fields).map(MarketplaceUi::csvField)
                .collect(java.util.stream.Collectors.joining(","));
    }

    /** Formats a listing expiry for readable marketplace tables. */
    static String expiry(Timestamp timestamp) {
        return timestamp == null ? "-" : timestamp.toLocalDateTime()
                .format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm"));
    }

    @FunctionalInterface
    interface Action {
        void run() throws Exception;
    }
}
