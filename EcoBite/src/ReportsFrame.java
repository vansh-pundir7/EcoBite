import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Shows dated food totals and top NGO and donor summaries. */
public class ReportsFrame extends JFrame {
    private final JTextField from = new JTextField(10);
    private final JTextField to = new JTextField(10);
    private final DefaultTableModel totals = readOnlyModel("Measure", "Value");
    private final DefaultTableModel ngos = readOnlyModel("Top NGOs", "KG received");
    private final DefaultTableModel donors = readOnlyModel("Top Donors", "KG donated");

    /** Creates the admin reports screen and loads the last thirty days. */
    public ReportsFrame() {
        Access.requireAdmin();
        LegacyUiStyle.prepare();
        setSize(900, 680);
        setMinimumSize(new Dimension(760, 560));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Reports"), BorderLayout.NORTH);
        LocalDate today = LocalDate.now();
        from.setText(today.minusDays(29).toString());
        to.setText(today.toString());
        JPanel dateBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        dateBar.add(new JLabel("From (yyyy-MM-dd)"));
        dateBar.add(from);
        dateBar.add(new JLabel("To (yyyy-MM-dd)"));
        dateBar.add(to);
        RoundedButton load = new RoundedButton("LOAD REPORT");
        LegacyUiStyle.setButtonStyle(load, "primary");
        RoundedButton export = new RoundedButton("EXPORT CSV");
        dateBar.add(load);
        dateBar.add(export);
        JPanel body = new JPanel(new GridLayout(3, 1, 0, 8));
        body.add(new JScrollPane(new JTable(totals)));
        body.add(new JScrollPane(new JTable(ngos)));
        body.add(new JScrollPane(new JTable(donors)));
        JPanel center = new JPanel(new BorderLayout());
        center.add(dateBar, BorderLayout.NORTH);
        center.add(body, BorderLayout.CENTER);
        add(LegacyUiStyle.fadeIn(center), BorderLayout.CENTER);
        load.addActionListener(event -> loadReports());
        export.addActionListener(event -> exportCsv());
        loadReports();
        LegacyUiStyle.styleFrame(this);
    }

    /** Loads the summary and top groups within the chosen date range. */
    private void loadReports() {
        Access.requireAdmin();
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(from.getText().trim());
            end = LocalDate.parse(to.getText().trim());
            if (end.isBefore(start)) {
                throw new DateTimeParseException("End date is before start date.", to.getText(), 0);
            }
        } catch (DateTimeParseException ex) {
            JOptionPane.showMessageDialog(this, "Enter valid dates in yyyy-MM-dd order.",
                    "Invalid Date Range", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            ReportService.Snapshot snapshot = ReportService.load(start, end);
            totals.setRowCount(0);
            totals.addRow(new Object[]{"Total food added (KG)", snapshot.added});
            totals.addRow(new Object[]{"KG delivered to NGOs", snapshot.delivered});
            totals.addRow(new Object[]{"KG given to shelters", snapshot.shelter});
            totals.addRow(new Object[]{"KG discarded", snapshot.discarded});
            fillTop(ngos, snapshot.ngos);
            fillTop(donors, snapshot.donors);
        } catch (Exception ex) {
            System.err.println("EcoBite report load failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to load reports.",
                    "Reports Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Adds report entries to one top-five table. */
    private void fillTop(DefaultTableModel model, java.util.List<ReportService.Entry> entries) {
        model.setRowCount(0);
        for (ReportService.Entry entry : entries) {
            model.addRow(new Object[]{entry.name, entry.quantity});
        }
    }

    /** Writes all report sections as escaped UTF-8 CSV. */
    private void exportCsv() {
        Access.requireAdmin();
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File("ecobite-report.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try (BufferedWriter writer = Files.newBufferedWriter(
                chooser.getSelectedFile().toPath(), StandardCharsets.UTF_8)) {
            writeModel(writer, "Summary", totals);
            writeModel(writer, "Top NGOs", ngos);
            writeModel(writer, "Top Donors", donors);
            Toast.show(this, "Report exported.");
        } catch (Exception ex) {
            System.err.println("EcoBite report export failed: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Unable to export the report.",
                    "Export Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Writes one table as CSV rows with an escaped section name. */
    private void writeModel(BufferedWriter writer, String title, DefaultTableModel model)
            throws Exception {
        writer.write(csv(title));
        writer.newLine();
        for (int column = 0; column < model.getColumnCount(); column++) {
            if (column > 0) {
                writer.write(',');
            }
            writer.write(csv(model.getColumnName(column)));
        }
        writer.newLine();
        for (int row = 0; row < model.getRowCount(); row++) {
            for (int column = 0; column < model.getColumnCount(); column++) {
                if (column > 0) {
                    writer.write(',');
                }
                writer.write(csv(String.valueOf(model.getValueAt(row, column))));
            }
            writer.newLine();
        }
        writer.newLine();
    }

    /** Quotes a CSV value and doubles embedded quotes. */
    static String csv(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    /** Creates a read-only table model with the given headers. */
    private static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }
}
