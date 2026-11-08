import javax.swing.*;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;

/** Provides EcoBite's shared colors, components, and recursive Swing styling. */
final class LegacyUiStyle {
    static final String APP_NAME = "EcoBite - A Two Tier Food Rescue Project";

    static final Color BACKGROUND = new Color(13, 24, 21);
    static final Color SURFACE = new Color(24, 43, 36);
    static final Color SURFACE_RAISED = new Color(31, 54, 45);
    static final Color BRAND = new Color(56, 210, 137);
    static final Color GREEN_LIGHT = new Color(106, 235, 169);
    static final Color BLUE = new Color(73, 151, 221);
    static final Color ORANGE = new Color(201, 125, 44);
    static final Color PURPLE = new Color(151, 111, 193);
    static final Color TEAL = new Color(42, 153, 133);
    static final Color RED = new Color(179, 69, 61);
    static final Color DISABLED = new Color(73, 87, 79);
    static final Color TEXT = new Color(239, 247, 242);
    static final Color MUTED = new Color(163, 184, 171);
    static final Color BORDER = new Color(58, 83, 70);
    static final Color GRID = new Color(43, 67, 55);
    static final Color DANGER = new Color(220, 105, 96);
    static final Font BODY = new Font("SansSerif", Font.PLAIN, 14);
    static final Font BODY_BOLD = new Font("SansSerif", Font.BOLD, 14);
    static final Font HEADING = new Font("SansSerif", Font.BOLD, 22);

    private LegacyUiStyle() {
    }

    /** Installs the shared dark palette before a screen is constructed. */
    static void prepare() {
        UIManager.put("OptionPane.background", SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("OptionPane.messageFont", BODY);
        UIManager.put("OptionPane.buttonFont", BODY_BOLD);
        UIManager.put("Panel.background", BACKGROUND);
        UIManager.put("Label.font", BODY);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("Button.font", BODY_BOLD);
        UIManager.put("Button.background", BRAND);
        UIManager.put("Button.foreground", BACKGROUND);
        UIManager.put("TextField.font", BODY);
        UIManager.put("TextField.background", new Color(17, 32, 27));
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", GREEN_LIGHT);
        UIManager.put("PasswordField.font", BODY);
        UIManager.put("PasswordField.background", new Color(17, 32, 27));
        UIManager.put("PasswordField.foreground", TEXT);
        UIManager.put("TextArea.font", BODY);
        UIManager.put("TextArea.background", new Color(17, 32, 27));
        UIManager.put("TextArea.foreground", TEXT);
        UIManager.put("TextArea.caretForeground", GREEN_LIGHT);
        UIManager.put("ComboBox.background", new Color(17, 32, 27));
        UIManager.put("ComboBox.foreground", TEXT);
        UIManager.put("ComboBox.selectionBackground", new Color(25, 105, 76));
        UIManager.put("ComboBox.selectionForeground", Color.WHITE);
        UIManager.put("CheckBox.font", BODY);
        UIManager.put("CheckBox.foreground", TEXT);
        UIManager.put("Table.font", BODY);
        UIManager.put("TableHeader.font", BODY_BOLD);
        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.selectionBackground", new Color(25, 137, 91));
        UIManager.put("Table.selectionForeground", Color.WHITE);
        UIManager.put("TableHeader.background", SURFACE_RAISED);
        UIManager.put("TableHeader.foreground", BRAND);
        UIManager.put("ScrollBar.width", 12);
    }

    /** Creates a paint for a vertical two-color gradient. */
    static Paint gradient(Color start, Color end, int height) {
        return new GradientPaint(0, 0, start, 0, Math.max(1, height), end);
    }

    /** Wraps content in a brief EDT-driven fade-in transition. */
    static JPanel fadeIn(JComponent content) {
        return new FadePanel(content);
    }

    static JScrollPane scrollablePage(JComponent content) {
        JScrollPane scroll = new JScrollPane(content,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getHorizontalScrollBar().setUnitIncrement(24);
        return scroll;
    }

    static JPanel createHeader(String section) {
        return createHeader(section, null);
    }

    /** Creates the shared gradient header with an optional signed-in username. */
    static JPanel createHeader(String section, String username) {
        JPanel header = new JPanel(new BorderLayout(16, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setPaint(gradient(new Color(21, 64, 47), SURFACE, getHeight()));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.dispose();
            }
        };
        header.setOpaque(false);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                BorderFactory.createEmptyBorder(16, 22, 16, 22)));
        header.putClientProperty("ecobite.custom", Boolean.TRUE);

        JPanel brand = new JPanel(new BorderLayout(10, 0));
        brand.setOpaque(false);
        LogoMark mark = new LogoMark();
        brand.add(mark, BorderLayout.WEST);
        JPanel brandText = new JPanel();
        brandText.setOpaque(false);
        brandText.setLayout(new BoxLayout(brandText, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("EcoBite");
        title.setFont(new Font("SansSerif", Font.BOLD, 20));
        title.setForeground(TEXT);
        preserveLabelStyle(title);
        JLabel tagline = new JLabel("A Two Tier Food Rescue Project");
        tagline.setFont(new Font("SansSerif", Font.BOLD, 10));
        tagline.setForeground(GREEN_LIGHT);
        preserveLabelStyle(tagline);
        brandText.add(title);
        brandText.add(tagline);
        brand.add(brandText, BorderLayout.CENTER);

        JPanel pageBlock = new JPanel();
        pageBlock.setOpaque(false);
        pageBlock.setLayout(new BoxLayout(pageBlock, BoxLayout.Y_AXIS));
        JLabel page = new JLabel(section);
        page.setFont(new Font("SansSerif", Font.BOLD, 17));
        page.setForeground(TEXT);
        page.setAlignmentX(Component.RIGHT_ALIGNMENT);
        preserveLabelStyle(page);
        pageBlock.add(page);
        if (username != null && !username.isBlank()) {
            JLabel welcome = new JLabel("Welcome, " + username);
            welcome.setFont(BODY);
            welcome.setForeground(GREEN_LIGHT);
            welcome.setAlignmentX(Component.RIGHT_ALIGNMENT);
            preserveLabelStyle(welcome);
            pageBlock.add(welcome);
        }
        header.add(brand, BorderLayout.WEST);
        header.add(pageBlock, BorderLayout.EAST);
        return header;
    }

    /** Creates a shared title and short description for page content. */
    static JPanel createIntro(String title, String subtitle) {
        JPanel intro = new JPanel(new BorderLayout(0, 5));
        intro.setOpaque(false);
        intro.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 4));
        JLabel heading = new JLabel(title);
        heading.setFont(HEADING);
        heading.setForeground(TEXT);
        preserveLabelStyle(heading);
        JLabel detail = new JLabel(subtitle);
        detail.setFont(BODY);
        detail.setForeground(MUTED);
        preserveLabelStyle(detail);
        intro.add(heading, BorderLayout.NORTH);
        intro.add(detail, BorderLayout.CENTER);
        return intro;
    }

    /** Keeps a label's chosen font and color when the frame is styled. */
    static void preserveLabelStyle(JLabel label) {
        label.putClientProperty("ecobite.keepStyle", Boolean.TRUE);
    }

    /** Marks a button as primary or destructive before shared styling is applied. */
    static void setButtonStyle(JButton button, String variant) {
        button.putClientProperty("ecobite.buttonStyle", variant);
        if (button instanceof RoundedButton rounded) {
            rounded.setVariant(variant);
        }
    }

    /** Applies shared styling while leaving opted-out custom components untouched. */
    static void styleFrame(JFrame frame) {
        frame.setTitle(APP_NAME);
        frame.getContentPane().setBackground(BACKGROUND);
        styleComponentTree(frame.getContentPane());
    }

    private static void styleComponentTree(Container container) {
        for (Component component : container.getComponents()) {
            boolean custom = component instanceof JComponent swing
                    && Boolean.TRUE.equals(swing.getClientProperty("ecobite.custom"));
            if (!custom) {
                if (component instanceof JPanel panel && panel.isOpaque()
                        && !Boolean.TRUE.equals(panel.getClientProperty("ecobite.card"))) {
                    panel.setBackground(SURFACE);
                } else if (component instanceof JLabel label
                        && label.getClientProperty("ecobite.keepStyle") == null) {
                    label.setFont(BODY);
                    label.setForeground(TEXT);
                } else if (component instanceof JButton button) {
                    styleButton(button);
                } else if (component instanceof JTable table) {
                    styleTable(table);
                } else if (component instanceof JTextField field) {
                    styleTextField(field);
                } else if (component instanceof JTextArea area) {
                    styleTextArea(area);
                } else if (component instanceof JComboBox<?> comboBox) {
                    comboBox.setFont(BODY);
                    comboBox.setForeground(TEXT);
                    comboBox.setBackground(new Color(17, 32, 27));
                } else if (component instanceof JCheckBox checkBox) {
                    checkBox.setFont(BODY);
                    checkBox.setForeground(TEXT);
                    checkBox.setOpaque(false);
                } else if (component instanceof JScrollPane scrollPane) {
                    styleScrollPane(scrollPane);
                }
            }
            if (component instanceof Container childContainer) {
                styleComponentTree(childContainer);
            }
        }
    }

    private static void styleTextField(JTextField field) {
        field.setFont(BODY);
        field.setForeground(TEXT);
        field.setBackground(new Color(17, 32, 27));
        field.setCaretColor(GREEN_LIGHT);
        field.setBorder(focusBorder(field.hasFocus()));
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent event) {
                field.setBorder(focusBorder(true));
            }

            @Override
            public void focusLost(FocusEvent event) {
                field.setBorder(focusBorder(false));
            }
        });
    }

    private static void styleTextArea(JTextArea area) {
        area.setFont(BODY);
        area.setForeground(TEXT);
        area.setBackground(new Color(17, 32, 27));
        area.setCaretColor(GREEN_LIGHT);
        area.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(7, 9, 7, 9)));
    }

    private static javax.swing.border.Border focusBorder(boolean focused) {
        Color color = focused ? GREEN_LIGHT : BORDER;
        int width = focused ? 2 : 1;
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(color, width),
                BorderFactory.createEmptyBorder(7, 9, 7, 9));
    }

    private static void styleScrollPane(JScrollPane scrollPane) {
        scrollPane.setBorder(BorderFactory.createLineBorder(GRID));
        scrollPane.getViewport().setBackground(SURFACE);
        for (JScrollBar bar : new JScrollBar[]{scrollPane.getVerticalScrollBar(),
                scrollPane.getHorizontalScrollBar()}) {
            bar.setOpaque(false);
            bar.setUI(new BasicScrollBarUI() {
                @Override
                protected void configureScrollBarColors() {
                    thumbColor = new Color(70, 126, 96);
                    trackColor = SURFACE;
                }

                @Override
                protected JButton createDecreaseButton(int orientation) {
                    return zeroButton();
                }

                @Override
                protected JButton createIncreaseButton(int orientation) {
                    return zeroButton();
                }

                private JButton zeroButton() {
                    JButton button = new JButton();
                    button.setPreferredSize(new Dimension(0, 0));
                    button.setMinimumSize(new Dimension(0, 0));
                    button.setMaximumSize(new Dimension(0, 0));
                    return button;
                }
            });
        }
    }

    /** Applies an idempotent shared button style without overriding custom sizing. */
    private static void styleButton(JButton button) {
        String variant = (String) button.getClientProperty("ecobite.buttonStyle");
        if (button instanceof RoundedButton rounded) {
            rounded.setVariant(variant == null ? "default" : variant);
            return;
        }
        Color background = "danger".equals(variant) ? new Color(86, 43, 40)
                : "primary".equals(variant) ? BRAND : SURFACE_RAISED;
        Color foreground = "primary".equals(variant) ? BACKGROUND : TEXT;
        button.setFont(BODY_BOLD);
        button.setForeground(foreground);
        button.setBackground(background);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(7, 12, 7, 12)));
        if (!Boolean.TRUE.equals(button.getClientProperty("ecobite.styleListenerAdded"))) {
            button.putClientProperty("ecobite.styleListenerAdded", Boolean.TRUE);
            Color hover = "danger".equals(variant) ? new Color(112, 52, 48)
                    : "primary".equals(variant) ? GREEN_LIGHT : new Color(43, 72, 57);
            button.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(java.awt.event.MouseEvent event) {
                    button.setBackground(hover);
                }

                @Override
                public void mouseExited(java.awt.event.MouseEvent event) {
                    button.setBackground(background);
                }
            });
        }
    }

    private static void styleTable(JTable table) {
        table.setFont(BODY);
        table.setForeground(TEXT);
        table.setBackground(SURFACE);
        table.setGridColor(GRID);
        table.setRowHeight(38);
        table.setSelectionBackground(new Color(25, 105, 76));
        table.setSelectionForeground(Color.WHITE);
        table.setFillsViewportHeight(true);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        JTableHeader header = table.getTableHeader();
        header.setFont(BODY_BOLD);
        header.setForeground(GREEN_LIGHT);
        header.setBackground(SURFACE_RAISED);
        header.setPreferredSize(new Dimension(header.getPreferredSize().width, 40));
        header.setReorderingAllowed(false);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        header.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable source, Object value,
                    boolean selected, boolean focused, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(
                        source, value, selected, focused, row, column);
                label.setFont(BODY_BOLD);
                label.setForeground(GREEN_LIGHT);
                label.setBackground(SURFACE_RAISED);
                label.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
                return label;
            }
        });
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable source, Object value,
                    boolean selected, boolean focused, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(
                        source, value, selected, focused, row, column);
                label.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
                boolean hovered = row == hoveredRow(source);
                label.setBackground(selected ? new Color(25, 105, 76)
                        : hovered ? SURFACE_RAISED : row % 2 == 0 ? SURFACE : BACKGROUND);
                Color status = statusColor(value);
                label.setForeground(selected ? Color.WHITE
                        : "status".equalsIgnoreCase(source.getColumnName(column)) && status != null
                        ? Color.WHITE : TEXT);
                label.setHorizontalAlignment(value instanceof Number
                        ? SwingConstants.RIGHT : SwingConstants.LEFT);
                return label;
            }
        });
        table.putClientProperty("ecobite.tableStyled", Boolean.TRUE);
        if (!Boolean.TRUE.equals(table.getClientProperty("ecobite.hoverInstalled"))) {
            table.putClientProperty("ecobite.hoverInstalled", Boolean.TRUE);
            table.putClientProperty("ecobite.hoverRow", -1);
            table.addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(java.awt.event.MouseEvent event) {
                    int row = table.rowAtPoint(event.getPoint());
                    int old = hoveredRow(table);
                    if (row != old) {
                        table.putClientProperty("ecobite.hoverRow", row);
                        if (old >= 0) {
                            table.repaint(table.getCellRect(old, 0, true));
                        }
                        if (row >= 0) {
                            table.repaint(table.getCellRect(row, 0, true));
                        }
                    }
                }
            });
            table.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseExited(java.awt.event.MouseEvent event) {
                    int old = hoveredRow(table);
                    table.putClientProperty("ecobite.hoverRow", -1);
                    if (old >= 0) {
                        table.repaint(table.getCellRect(old, 0, true));
                    }
                }
            });
        }
        for (int column = 0; column < table.getColumnModel().getColumnCount(); column++) {
            String name = table.getColumnName(column).toLowerCase();
            int width = name.equals("id") || name.equals("req id") ? 60
                    : name.contains("qty") ? 95
                    : name.contains("phone") ? 125
                    : name.equals("status") ? 140
                    : name.contains("time") ? 145 : 125;
            table.getColumnModel().getColumn(column).setPreferredWidth(width);
            if (name.equals("status")) {
                table.getColumnModel().getColumn(column)
                        .setCellRenderer(new StatusBadgeRenderer());
            } else if (name.equals("time left")) {
                table.getColumnModel().getColumn(column).setCellRenderer(new TimeLeftRenderer());
            }
        }
    }

    private static int hoveredRow(JTable table) {
        Object value = table.getClientProperty("ecobite.hoverRow");
        return value instanceof Integer row ? row : -1;
    }

    /** Returns the contrasting badge color for a known status value. */
    static Color statusColor(Object value) {
        if (value == null) {
            return SURFACE_RAISED;
        }
        return switch (value.toString().toUpperCase()) {
            case "AVAILABLE" -> new Color(27, 105, 66);
            case "REQUESTED", "PENDING" -> new Color(34, 79, 125);
            case "ANIMAL_REVIEW" -> new Color(128, 77, 25);
            case "COMPLETED" -> new Color(27, 101, 88);
            case "DISCARDED", "REJECTED" -> new Color(125, 48, 47);
            default -> SURFACE_RAISED;
        };
    }

    private static final class TimeLeftRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            String text = value == null ? "" : value.toString();
            setText(text);
            setHorizontalAlignment(SwingConstants.CENTER);
            setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
            setBackground(selected ? table.getSelectionBackground()
                    : row == hoveredRow(table) ? SURFACE_RAISED
                    : row % 2 == 0 ? SURFACE : BACKGROUND);
            setForeground(selected ? Color.WHITE : timeColor(table, text));
            return this;
        }

        private Color timeColor(JTable table, String text) {
            if ("TIME FINISHED".equals(text)) {
                return new Color(255, 164, 157);
            }
            String[] parts = text.split(":");
            if (parts.length != 3) {
                return TEXT;
            }
            try {
                long seconds = Long.parseLong(parts[0]) * 3600
                        + Long.parseLong(parts[1]) * 60 + Long.parseLong(parts[2]);
                if (seconds < 60) {
                    Object phase = table.getClientProperty("ecobite.timePulse");
                    double wave = phase instanceof Integer tick
                            ? 0.5 + 0.5 * Math.sin(tick * Math.PI / 60) : 0.5;
                    return new Color(255, 105 + (int) (50 * wave), 105 + (int) (40 * wave));
                }
                return seconds < 600 ? new Color(255, 137, 128)
                        : seconds < 3600 ? new Color(255, 174, 99) : GREEN_LIGHT;
            } catch (NumberFormatException ex) {
                return TEXT;
            }
        }
    }

    private static final class LogoMark extends JComponent {
        LogoMark() {
            setPreferredSize(new Dimension(42, 42));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(gradient(BRAND, TEAL, getHeight()));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 15, 15);
            g.setColor(BACKGROUND);
            g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawArc(11, 12, 20, 20, 30, 290);
            g.drawLine(18, 27, 27, 18);
            g.drawLine(19, 20, 24, 26);
            g.dispose();
        }
    }

    private static final class FadePanel extends JPanel {
        private float alpha;
        private final Timer timer;

        FadePanel(JComponent content) {
            super(new BorderLayout());
            putClientProperty("ecobite.custom", Boolean.TRUE);
            setOpaque(false);
            add(content, BorderLayout.CENTER);
            timer = new Timer(16, null);
            timer.addActionListener(event -> {
                alpha = Math.min(1f, alpha + 0.075f);
                repaint();
                if (alpha >= 1f) {
                    timer.stop();
                }
            });
        }

        @Override
        public void addNotify() {
            super.addNotify();
            if (alpha < 1f) {
                timer.start();
            }
        }

        @Override
        public void removeNotify() {
            timer.stop();
            super.removeNotify();
        }

        @Override
        protected void paintChildren(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setComposite(AlphaComposite.SrcOver.derive(alpha));
            super.paintChildren(g);
            g.dispose();
        }
    }
}
