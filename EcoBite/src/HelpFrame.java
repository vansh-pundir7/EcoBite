import javax.swing.*;
import java.awt.*;

/** Shows the version and short role guides. */
public class HelpFrame extends JFrame {
    /** Creates the help page using the shared EcoBite theme. */
    public HelpFrame() {
        Access.requireReady();
        LegacyUiStyle.prepare();
        setSize(760, 560);
        setMinimumSize(new Dimension(620, 460));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(LegacyUiStyle.createHeader("Help & About"), BorderLayout.NORTH);
        JTextArea text = new JTextArea(
                "EcoBite version 2.0\n"
                        + "University food-waste rescue project team\n\n"
                        + "ADMIN\nReview pending NGO requests, manage users, inspect food, "
                        + "and open reports and activity history.\n\n"
                        + "NGO\nSearch available human food, request it, track your requests, "
                        + "and cancel requests that are still pending.\n\n"
                        + "DONOR\nAdd surplus food, follow its status, and review completed "
                        + "or discarded donations.\n\n"
                        + "Use Profile to update your contact details. Contact an administrator "
                        + "if you need a password reset.");
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
        add(LegacyUiStyle.fadeIn(new JScrollPane(text)), BorderLayout.CENTER);
        LegacyUiStyle.styleFrame(this);
    }
}
