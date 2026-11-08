import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/** Signs in an account and opens its role-based home screen. */
public class LoginFrame extends JFrame {
    private static String lastUsedTab = "ADMIN";
    private final JTextField userField = new JTextField(18);
    private final JPasswordField passField = new JPasswordField(18);
    private final JCheckBox showPassword = new JCheckBox("Show password");
    private final RoundedButton loginButton = new RoundedButton("SIGN IN");
    private final RoundedButton adminTab = new RoundedButton("♙  Admin Login");
    private final RoundedButton ngoTab = new RoundedButton("♧  NGO Login");
    private final RoundedButton donorTab = new RoundedButton("♧  Donor Login");
    private final JLabel title = new JLabel("", SwingConstants.CENTER);
    private final JLabel statusLabel = new JLabel(" ");
    private final ShakePanel cardHolder = new ShakePanel();
    private final Timer shakeTimer;
    private final Timer lockTimer;
    private final Timer loginTimer;
    private final JButton signupLink = linkButton("Create account");
    private final JLabel forgotNote = new JLabel("Forgot password? Contact the admin");
    private String selectedTab;

    /** Creates the sign-in screen and account links. */
    public LoginFrame() {
        this(lastUsedTab);
    }

    /** Opens the requested login tab. */
    public LoginFrame(String initialTab) {
        LegacyUiStyle.prepare();
        selectedTab = normalizeTab(initialTab);
        lastUsedTab = selectedTab;
        showPassword.setForeground(LegacyUiStyle.TEXT);
        showPassword.setOpaque(false);
        setSize(740, 700);
        setMinimumSize(new Dimension(660, 650));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Sign In"), BorderLayout.NORTH);

        GradientPanel card = new GradientPanel(new GridBagLayout(),
                LegacyUiStyle.SURFACE_RAISED, LegacyUiStyle.SURFACE, 24);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(86, 145, 111)),
                BorderFactory.createEmptyBorder(18, 30, 18, 30)));
        card.putClientProperty("ecobite.custom", Boolean.TRUE);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 8, 6, 8);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 3;
        JPanel tabs = new JPanel(new GridLayout(1, 3, 8, 0));
        tabs.setOpaque(false);
        adminTab.setPreferredSize(new Dimension(180, 52));
        ngoTab.setPreferredSize(new Dimension(180, 52));
        donorTab.setPreferredSize(new Dimension(180, 52));
        tabs.add(adminTab);
        tabs.add(ngoTab);
        tabs.add(donorTab);
        card.add(tabs, c);
        c.gridy++;
        card.add(new BrandLogo(), c);
        c.gridy++;
        title.setFont(new Font("SansSerif", Font.BOLD, 23));
        title.setForeground(LegacyUiStyle.GREEN_LIGHT);
        LegacyUiStyle.preserveLabelStyle(title);
        card.add(title, c);
        c.gridy++;
        JLabel subtitle = new JLabel("Sign in to your EcoBite account", SwingConstants.CENTER);
        subtitle.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(subtitle);
        card.add(subtitle, c);
        c.gridwidth = 1;
        c.gridy++;
        card.add(new JLabel("Username"), c);
        c.gridx = 1;
        c.gridwidth = 2;
        c.weightx = 1;
        card.add(userField, c);
        c.gridx = 0;
        c.gridwidth = 1;
        c.weightx = 0;
        c.gridy++;
        card.add(new JLabel("Password"), c);
        c.gridx = 1;
        c.gridwidth = 2;
        c.weightx = 1;
        card.add(passField, c);
        c.gridy++;
        c.gridwidth = 1;
        c.weightx = 0;
        c.gridx = 1;
        c.gridwidth = 2;
        card.add(showPassword, c);
        c.gridx = 0;
        c.weightx = 0;
        c.gridy++;
        c.gridwidth = 3;
        statusLabel.setForeground(LegacyUiStyle.MUTED);
        statusLabel.setHorizontalAlignment(SwingConstants.CENTER);
        LegacyUiStyle.preserveLabelStyle(statusLabel);
        card.add(statusLabel, c);
        c.gridy++;
        LegacyUiStyle.setButtonStyle(loginButton, "primary");
        card.add(loginButton, c);
        c.gridy++;
        JPanel links = new JPanel(new FlowLayout(FlowLayout.CENTER, 18, 0));
        links.setOpaque(false);
        links.add(signupLink);
        forgotNote.setForeground(LegacyUiStyle.MUTED);
        LegacyUiStyle.preserveLabelStyle(forgotNote);
        links.add(forgotNote);
        card.add(links, c);

        cardHolder.setOpaque(false);
        cardHolder.add(card);
        JPanel center = new GradientPanel(new GridBagLayout(),
                new Color(18, 53, 41), LegacyUiStyle.BACKGROUND, 0);
        center.add(new ShadowPanel(cardHolder));
        add(LegacyUiStyle.fadeIn(center), BorderLayout.CENTER);

        char echo = passField.getEchoChar();
        showPassword.addActionListener(event ->
                passField.setEchoChar(showPassword.isSelected() ? (char) 0 : echo));
        loginButton.addActionListener(event -> beginLogin());
        adminTab.addActionListener(event -> selectTab("ADMIN"));
        ngoTab.addActionListener(event -> selectTab("NGO"));
        donorTab.addActionListener(event -> selectTab("DONOR"));
        passField.addActionListener(event -> beginLogin());
        userField.addActionListener(event -> passField.requestFocusInWindow());
        signupLink.addActionListener(event -> {
            if (!"ADMIN".equals(selectedTab)) {
                new SignupFrame().setVisible(true);
            }
        });
        getRootPane().setDefaultButton(loginButton);
        shakeTimer = new Timer(16, event -> {
            cardHolder.advanceShake();
            if (!cardHolder.isShaking()) {
                ((Timer) event.getSource()).stop();
            }
        });
        lockTimer = new Timer(1000, event -> updateLockMessage());
        loginTimer = new Timer(80, event -> {
            ((Timer) event.getSource()).stop();
            login();
        });
        loginTimer.setRepeats(false);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                shakeTimer.stop();
                lockTimer.stop();
                loginTimer.stop();
            }
        });
        LegacyUiStyle.styleFrame(this);
        updateLoginTab();
    }

    /** Starts a sign-in attempt unless the username is temporarily locked. */
    private void beginLogin() {
        String username = userField.getText().trim();
        long remaining = LoginLockout.remaining(username, System.currentTimeMillis());
        if (remaining > 0) {
            showLockMessage(remaining);
            return;
        }
        loginButton.setText("Signing in...");
        loginButton.setEnabled(false);
        loginTimer.restart();
    }

    /** Checks credentials, records the login, and routes by role. */
    private void login() {
        String username = userField.getText().trim();
        String password = new String(passField.getPassword());
        if (username.isEmpty() || password.isEmpty()) {
            statusLabel.setText("Enter both your username and password.");
            restoreLoginButton();
            return;
        }
        long remaining = LoginLockout.remaining(username, System.currentTimeMillis());
        if (remaining > 0) {
            showLockMessage(remaining);
            restoreLoginButton();
            return;
        }
        try {
            AuthService.Result result = AuthService.authenticate(username, password, selectedTab);
            if (!result.success) {
                if (result.state.equals("LOCKED")) {
                    showLockMessage(result.lockMilliseconds);
                    lockTimer.start();
                } else if (result.state.equals("INACTIVE")) {
                    statusLabel.setText("This account is inactive. Contact an administrator.");
                    restoreLoginButton();
                } else if (result.state.equals("WRONG_TAB")) {
                    statusLabel.setText(wrongTabMessage(result));
                    restoreLoginButton();
                } else {
                    statusLabel.setText("The username or password is incorrect.");
                    cardHolder.shake();
                    shakeTimer.start();
                    restoreLoginButton();
                }
                return;
            }
            Session.start(result.userId, result.username, result.role, result.userType,
                    result.fullName, result.mustChangePassword);
            if (result.mustChangePassword) {
                new ChangePasswordFrame(true).setVisible(true);
            } else {
                HomeRouter.open();
            }
            dispose();
        } catch (Exception ex) {
            System.err.println("EcoBite sign-in failed: " + ex.getMessage());
            statusLabel.setText("Could not sign in. Check MySQL and try again.");
            restoreLoginButton();
        }
    }

    /** Changes the selected sign-in role. */
    private void selectTab(String tab) {
        selectedTab = normalizeTab(tab);
        lastUsedTab = tab;
        statusLabel.setText(" ");
        updateLoginTab();
    }

    /** Updates tab colors, title, and the links for the selected role. */
    private void updateLoginTab() {
        boolean admin = "ADMIN".equals(selectedTab);
        LegacyUiStyle.setButtonStyle(adminTab, admin ? "primary" : "default");
        LegacyUiStyle.setButtonStyle(ngoTab, "NGO".equals(selectedTab) ? "primary" : "default");
        LegacyUiStyle.setButtonStyle(donorTab, "DONOR".equals(selectedTab) ? "primary" : "default");
        title.setText(switch (selectedTab) {
            case "NGO" -> "NGO Sign In";
            case "DONOR" -> "Donor Sign In";
            default -> "Admin Sign In";
        });
        signupLink.setVisible(!admin);
        forgotNote.setVisible(!admin);
        revalidate();
        repaint();
    }

    private String wrongTabMessage(AuthService.Result result) {
        if ("ADMIN".equalsIgnoreCase(result.role)) {
            return "This is an admin account. Please use Admin Login.";
        }
        if ("NGO".equalsIgnoreCase(result.userType)) {
            return "This is an NGO account. Please use NGO Login.";
        }
        if ("DONOR".equalsIgnoreCase(result.userType)) {
            return "This is a donor account. Please use Donor Login.";
        }
        return "Choose the login option that matches your account.";
    }

    private static String normalizeTab(String tab) {
        if (tab == null) {
            return "ADMIN";
        }
        return switch (tab.trim().toUpperCase()) {
            case "NGO" -> "NGO";
            case "DONOR" -> "DONOR";
            case "USER" -> "NGO";
            default -> "ADMIN";
        };
    }

    /** Returns the tab last selected before logout. */
    static String lastUsedTab() {
        return lastUsedTab;
    }

    /** Updates the lock countdown shown below the password field. */
    private void updateLockMessage() {
        long remaining = LoginLockout.remaining(userField.getText(), System.currentTimeMillis());
        if (remaining <= 0) {
            lockTimer.stop();
            statusLabel.setText(" ");
            loginButton.setEnabled(true);
            loginButton.setText("SIGN IN");
        } else {
            showLockMessage(remaining);
        }
    }

    private void showLockMessage(long remaining) {
        long seconds = Math.max(1, (remaining + 999) / 1000);
        statusLabel.setText("Too many attempts. Try again in " + seconds + " seconds.");
        loginButton.setEnabled(false);
        loginButton.setText("WAIT " + seconds + "s");
    }

    private void restoreLoginButton() {
        if (LoginLockout.remaining(userField.getText(), System.currentTimeMillis()) <= 0) {
            loginButton.setText("SIGN IN");
            loginButton.setEnabled(true);
        }
    }

    private JButton linkButton(String text) {
        JButton button = new JButton(text);
        button.setForeground(LegacyUiStyle.GREEN_LIGHT);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("ecobite.keepStyle", Boolean.TRUE);
        return button;
    }

    private static final class BrandLogo extends JComponent {
        BrandLogo() {
            setPreferredSize(new Dimension(58, 52));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(new GradientPaint(0, 0, LegacyUiStyle.BRAND,
                    getWidth(), getHeight(), LegacyUiStyle.BLUE));
            int x = (getWidth() - 48) / 2;
            g.fillRoundRect(x, 0, 48, 48, 18, 18);
            g.setColor(LegacyUiStyle.BACKGROUND);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawArc(x + 12, 12, 23, 24, 25, 300);
            g.drawLine(x + 20, 29, x + 31, 18);
            g.drawLine(x + 21, 21, x + 28, 29);
            g.dispose();
        }
    }

    private static final class ShadowPanel extends JPanel {
        ShadowPanel(JComponent child) {
            super(new BorderLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
            add(child, BorderLayout.CENTER);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (int layer = 6; layer > 0; layer--) {
                g.setColor(new Color(0, 0, 0, 5 + layer));
                g.fillRoundRect(2, layer + 2, getWidth() - 4, getHeight() - 10,
                        24 + layer, 24 + layer);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class ShakePanel extends JPanel {
        private int offset;
        private int ticks;

        void shake() {
            ticks = 18;
            offset = 10;
            repaint();
        }

        void advanceShake() {
            ticks--;
            offset = ticks <= 0 ? 0 : (ticks % 2 == 0 ? 8 : -8);
            repaint();
        }

        boolean isShaking() {
            return ticks > 0;
        }

        @Override
        protected void paintChildren(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.translate(offset, 0);
            super.paintChildren(g);
            g.dispose();
        }
    }
}
