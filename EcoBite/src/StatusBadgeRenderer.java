import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;

/** Renders table status values as readable rounded pills. */
final class StatusBadgeRenderer extends DefaultTableCellRenderer {
    StatusBadgeRenderer() {
        setHorizontalAlignment(SwingConstants.CENTER);
        setOpaque(false);
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value,
            boolean selected, boolean focused, int row, int column) {
        super.getTableCellRendererComponent(table, value, selected, focused, row, column);
        setText(value == null ? "" : value.toString().replace('_', ' '));
        setForeground(selected ? Color.WHITE : LegacyUiStyle.TEXT);
        setBackground(LegacyUiStyle.statusColor(value));
        setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        setOpaque(false);
        return this;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Color fill = getBackground();
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(fill == null ? LegacyUiStyle.SURFACE_RAISED : fill);
        g.fillRoundRect(7, 5, getWidth() - 14, getHeight() - 10, 18, 18);
        g.dispose();
        super.paintComponent(graphics);
    }
}
