import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;

/** Collects and saves a new food donation. */
public class AddFoodFrame extends JFrame {

    private final PlaceholderTextField nameField = new PlaceholderTextField("e.g. Fresh vegetables", 20);
    private final PlaceholderTextField quantityField = new PlaceholderTextField("e.g. 12.5", 20);
    private final PlaceholderTextField hoursField = new PlaceholderTextField("e.g. 4", 20);
    private final PlaceholderTextField priceField = new PlaceholderTextField("e.g. 25.00", 20);
    private final JToggleButton humanToggle = new TypeToggle("HUMAN FOOD");
    private final JToggleButton animalToggle = new TypeToggle("ANIMAL FOOD");
    private final JLabel nameHint = new JLabel("Up to 50 characters.");
    private final JLabel quantityHint = new JLabel("Greater than 0 and up to 100,000 KG.");
    private final JLabel hoursHint = new JLabel("Choose a quick expiry or enter up to 8,760 hours.");

    /** Creates the aligned food form and its short guidance hints. */
    public AddFoodFrame() {
        if (Session.hasRole("ADMIN")) {
            Access.requireAdmin();
        } else {
            Access.requireDonor();
        }
        LegacyUiStyle.prepare();
        hoursField.setText("4");
        priceField.setText("10.00");
        setSize(700, 600);
        setMinimumSize(new Dimension(620, 550));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Add Food"), BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        form.setBorder(BorderFactory.createEmptyBorder(10, 36, 12, 36));
        addField(form, 0, "Food name", nameField, nameHint);
        addField(form, 1, "Quantity (KG)", quantityField, quantityHint);
        addField(form, 2, "Food type", createTypeSelector(),
                styledHint("Choose the intended food category."));
        addField(form, 3, "Expiry (hours)", createExpiryEditor(), hoursHint);
        if (Session.hasUserType("DONOR")) {
            addField(form, 4, "Price per KG (INR)", priceField,
                    styledHint("Set 0 to list as a free donation; a positive price enables bargaining."));
        }

        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.add(LegacyUiStyle.createIntro(
                "Create a food listing", "Add clear details to help food reach the right place."),
                BorderLayout.NORTH);
        center.add(form, BorderLayout.CENTER);
        add(LegacyUiStyle.fadeIn(center), BorderLayout.CENTER);

        RoundedButton save = new RoundedButton("SAVE FOOD");
        LegacyUiStyle.setButtonStyle(save, "primary");
        JPanel bottom = new JPanel();
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 0, 16, 0));
        bottom.add(save);
        add(bottom, BorderLayout.SOUTH);
        save.addActionListener(event -> saveFood());
        addValidationListeners();
        LegacyUiStyle.styleFrame(this);
        updateHints();
    }

    /** Adds one aligned editor row with a live validation hint. */
    private void addField(JPanel form, int row, String title, JComponent field, JLabel hint) {
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 6, 2, 6);
        c.anchor = GridBagConstraints.LINE_START;
        c.gridx = 0;
        c.gridy = row * 2;
        form.add(new JLabel(title + ":"), c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        form.add(field, c);
        styleHint(hint);
        c.gridy++;
        form.add(hint, c);
    }

    private JPanel createTypeSelector() {
        ButtonGroup group = new ButtonGroup();
        group.add(humanToggle);
        group.add(animalToggle);
        humanToggle.setSelected(true);
        animalToggle.setVisible(Session.hasRole("ADMIN") || Session.hasUserType("DONOR"));
        JPanel selector = new JPanel(new GridLayout(1, 2, 4, 0));
        selector.setOpaque(false);
        selector.add(humanToggle);
        selector.add(animalToggle);
        return selector;
    }

    private JPanel createExpiryEditor() {
        JPanel editor = new JPanel(new BorderLayout(8, 0));
        editor.setOpaque(false);
        editor.add(hoursField, BorderLayout.CENTER);
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        chips.setOpaque(false);
        for (String hours : new String[]{"1", "4", "12", "24"}) {
            RoundedButton chip = new RoundedButton(hours + "h");
            chip.setFont(new Font("SansSerif", Font.BOLD, 12));
            chip.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
            chip.setPreferredSize(new Dimension(52, 34));
            chip.addActionListener(event -> {
                hoursField.setText(hours);
                updateHoursHint();
            });
            chips.add(chip);
        }
        editor.add(chips, BorderLayout.EAST);
        return editor;
    }

    private void addValidationListeners() {
        DocumentListener listener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                updateHints();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                updateHints();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                updateHints();
            }
        };
        nameField.getDocument().addDocumentListener(listener);
        quantityField.getDocument().addDocumentListener(listener);
        hoursField.getDocument().addDocumentListener(listener);
    }

    private void updateHints() {
        updateHint(nameHint, nameField.getText().isBlank() ? null
                : Validator.foodName(nameField.getText()), "Up to 50 characters.",
                nameField.getText().isBlank());
        updateHint(quantityHint, quantityField.getText().isBlank() ? null
                : Validator.quantity(quantityField.getText()), "Greater than 0 and up to 100,000 KG.",
                quantityField.getText().isBlank());
        updateHoursHint();
    }

    private void updateHoursHint() {
        String text = hoursField.getText().trim();
        String error = null;
        if (!text.isEmpty()) {
            try {
                double hours = Double.parseDouble(text);
                if (!Double.isFinite(hours) || hours <= 0 || hours > 8760) {
                    error = "Enter a value greater than 0 and no more than 8,760.";
                }
            } catch (NumberFormatException ex) {
                error = "Expiry time must be a number of hours.";
            }
        }
        updateHint(hoursHint, error, "Choose a quick expiry or enter up to 8,760 hours.", text.isEmpty());
    }

    private void updateHint(JLabel hint, String error, String neutral, boolean empty) {
        if (error == null) {
            hint.setText(neutral);
            hint.setForeground(empty ? LegacyUiStyle.MUTED : LegacyUiStyle.GREEN_LIGHT);
        } else {
            hint.setText(error);
            hint.setForeground(new Color(255, 151, 143));
        }
    }

    private JLabel styledHint(String text) {
        JLabel hint = new JLabel(text);
        return hint;
    }

    private void styleHint(JLabel hint) {
        hint.setFont(new Font("SansSerif", Font.PLAIN, 12));
        hint.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(hint);
    }

    /** Validates and inserts the new donation. */
    private void saveFood() {
        if (Session.hasRole("ADMIN")) {
            Access.requireAdmin();
        } else {
            Access.requireDonor();
        }
        String name = nameField.getText().trim();
        String error = Validator.foodName(name);
        if (error == null) {
            error = Validator.quantity(quantityField.getText());
        }
        if (error != null) {
            showMessage(error, JOptionPane.WARNING_MESSAGE);
            return;
        }
        double hours;
        try {
            hours = Double.parseDouble(hoursField.getText().trim());
        } catch (NumberFormatException ex) {
            showMessage("Expiry time must be a number of hours.", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!Double.isFinite(hours) || hours <= 0 || hours > 8760) {
            showMessage("Expiry time must be greater than 0 and no more than 8,760 hours.",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        try {
            String price = Session.hasUserType("DONOR") ? priceField.getText().trim() : "0";
            error = Validator.pricePerKg(price);
            if (error != null) {
                showMessage(error, JOptionPane.WARNING_MESSAGE);
                return;
            }
            FoodService.add(name, quantityField.getText().trim(),
                    animalToggle.isSelected() ? "ANIMAL" : "HUMAN",
                    hoursField.getText().trim(), price);
            Toast.show(this, "Food was added successfully.");
            nameField.setText("");
            quantityField.setText("");
        } catch (Exception ex) {
            System.err.println("EcoBite could not save food: " + ex.getMessage());
            showMessage("Unable to save food. Check MySQL and the database setup.",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Shows a concise validation or save error. */
    private void showMessage(String message, int type) {
        JOptionPane.showMessageDialog(this, message, "EcoBite", type);
    }

    private static final class PlaceholderTextField extends JTextField {
        private final String placeholder;

        PlaceholderTextField(String placeholder, int columns) {
            super(columns);
            this.placeholder = placeholder;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (getText().isEmpty() && !hasFocus()) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setColor(new Color(145, 167, 153));
                g.setFont(getFont());
                Insets insets = getInsets();
                g.drawString(placeholder, insets.left, getHeight() / 2 + g.getFontMetrics().getAscent() / 3);
                g.dispose();
            }
        }
    }

    private static final class TypeToggle extends JToggleButton {
        TypeToggle(String label) {
            super(label);
            putClientProperty("ecobite.custom", Boolean.TRUE);
            setFont(LegacyUiStyle.BODY_BOLD);
            setForeground(LegacyUiStyle.TEXT);
            setFocusPainted(false);
            setBorder(BorderFactory.createEmptyBorder(9, 14, 9, 14));
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(isSelected() ? new Color(34, 111, 77) : LegacyUiStyle.SURFACE_RAISED);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
