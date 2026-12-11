import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Shows the shared inventory of available human and animal food to signed-in users. */
final class AvailableFoodPanel extends JPanel {
    private static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm");

    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Type", "Food", "Quantity (KG)", "Expires"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JLabel status = new JLabel(" ");
    private final JTextField search = new JTextField(14);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
    private final JButton allTypes = new RoundedButton("ALL");
    private final JButton humanType = new RoundedButton("HUMAN");
    private final JButton animalType = new RoundedButton("ANIMAL");
    private final Timer refreshTimer;
    private String selectedType;

    AvailableFoodPanel() {
        Access.requireUser();
        setLayout(new BorderLayout(8, 8));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 22, 12, 22));

        JLabel heading = new JLabel("Available Food Inventory");
        heading.setFont(LegacyUiStyle.BODY_BOLD);
        heading.setForeground(LegacyUiStyle.TEXT);
        LegacyUiStyle.preserveLabelStyle(heading);
        JButton refresh = new RoundedButton("REFRESH");
        JPanel titleRow = new JPanel(new BorderLayout(8, 0));
        titleRow.setOpaque(false);
        titleRow.add(heading, BorderLayout.WEST);
        titleRow.add(refresh, BorderLayout.EAST);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        filters.setOpaque(false);
        filters.add(allTypes);
        filters.add(humanType);
        filters.add(animalType);
        filters.add(new JLabel("Search"));
        filters.add(search);
        JPanel header = new JPanel(new BorderLayout(0, 5));
        header.setOpaque(false);
        header.add(titleRow, BorderLayout.NORTH);
        header.add(filters, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);

        JTable table = new JTable(model);
        table.setFillsViewportHeight(true);
        table.setPreferredScrollableViewportSize(
                new Dimension(620, table.getRowHeight() * 5));
        table.setRowSorter(sorter);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.getColumnModel().getColumn(0).setPreferredWidth(90);
        table.getColumnModel().getColumn(1).setPreferredWidth(240);
        table.getColumnModel().getColumn(2).setPreferredWidth(150);
        table.getColumnModel().getColumn(3).setPreferredWidth(200);
        add(new JScrollPane(table), BorderLayout.CENTER);
        status.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(status);
        add(status, BorderLayout.SOUTH);

        refresh.addActionListener(event -> loadFood());
        allTypes.addActionListener(event -> {
            selectedType = null;
            applyFilter();
        });
        humanType.addActionListener(event -> {
            selectedType = "HUMAN";
            applyFilter();
        });
        animalType.addActionListener(event -> {
            selectedType = "ANIMAL";
            applyFilter();
        });
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                applyFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                applyFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                applyFilter();
            }
        });
        selectedType = null;
        updateFilterButtons();
        refreshTimer = new Timer(15_000, event -> loadFood());
        refreshTimer.start();
        loadFood();
    }

    /** Stops periodic refresh when the containing dashboard closes. */
    void stop() {
        refreshTimer.stop();
    }

    private void loadFood() {
        if (!Session.hasRole("USER")
                || !(Session.hasUserType("NGO") || Session.hasUserType("DONOR"))) {
            refreshTimer.stop();
            return;
        }
        try {
            model.setRowCount(0);
            for (FoodService.AvailableListing listing : FoodService.availableFood()) {
                Timestamp expiry = listing.expiry();
                model.addRow(new Object[]{listing.type(), listing.name(),
                        listing.quantity().toPlainString(),
                        expiry == null ? "-" : expiry.toLocalDateTime().format(EXPIRY_FORMAT)});
            }
            applyFilter();
        } catch (Exception ex) {
            System.err.println("EcoBite shared food load failed: " + ex.getMessage());
            status.setText("Unable to load available food. Check the database connection.");
        }
    }

    private void applyFilter() {
        String query = search.getText().trim().toLowerCase(Locale.ROOT);
        sorter.setRowFilter(new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                String type = String.valueOf(entry.getValue(0));
                String name = String.valueOf(entry.getValue(1));
                return (selectedType == null || selectedType.equals(type))
                        && (query.isEmpty() || name.toLowerCase(Locale.ROOT).contains(query));
            }
        });
        updateFilterButtons();
        int visible = sorter.getViewRowCount();
        status.setText(visible == 0
                ? "No food matches this filter."
                : visible + " listing(s) shown; ALL includes human and animal food.");
    }

    private void updateFilterButtons() {
        styleFilterButton(allTypes, selectedType == null);
        styleFilterButton(humanType, "HUMAN".equals(selectedType));
        styleFilterButton(animalType, "ANIMAL".equals(selectedType));
    }

    private void styleFilterButton(JButton button, boolean selected) {
        LegacyUiStyle.setButtonStyle(button, selected ? "primary" : null);
        if (button instanceof RoundedButton rounded) {
            rounded.setVariant(selected ? "primary" : null);
        }
    }
}
