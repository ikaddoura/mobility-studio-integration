package de.mobilitystudio.config;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;

import com.formdev.flatlaf.ui.FlatLineBorder;

import de.mobilitystudio.gui.Theme;

/**
 * A framed panel with a header that folds its content away: one parameter set in the config editor. Folded, the
 * header shows a summary of the content.
 */
class CollapsibleCard extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JButton titleButton;
    private final JLabel summaryLabel = new JLabel();
    private final JComponent content;
    private final transient Supplier<String> summary;
    private final transient Consumer<Boolean> onToggle;

    /**
     * @param summary  the text beside the title while the content is folded
     * @param onToggle is told whether the content is shown, whenever that changes
     * @param actions  buttons at the right of the header
     */
    CollapsibleCard(String title, Supplier<String> summary, JComponent content, boolean expanded,
            Consumer<Boolean> onToggle, Component... actions) {
        super(new BorderLayout());
        this.content = content;
        this.summary = summary;
        this.onToggle = onToggle;
        setAlignmentX(Component.LEFT_ALIGNMENT);
        setBorder(new FlatLineBorder(new Insets(1, 1, 1, 1), Theme.color(0xD0D5DC, 0x55595C), 1, 8));

        titleButton = new JButton(title);
        titleButton.setFont(titleButton.getFont().deriveFont(Font.BOLD));
        titleButton.setHorizontalAlignment(SwingConstants.LEADING);
        titleButton.setContentAreaFilled(false);
        titleButton.setBorder(new EmptyBorder(6, 8, 6, 8));
        titleButton.setIconTextGap(6);
        titleButton.addActionListener(e -> setExpanded(!isExpanded()));

        summaryLabel.setForeground(mutedColor());
        // Too long for the header: cut off instead of widening the page.
        summaryLabel.setMinimumSize(new Dimension(0, 0));

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 2));
        actionPanel.setOpaque(false);
        for (Component action : actions) actionPanel.add(action);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(titleButton, BorderLayout.WEST);
        header.add(summaryLabel, BorderLayout.CENTER);
        header.add(actionPanel, BorderLayout.EAST);
        header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        header.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                setExpanded(!isExpanded());
            }
        });

        content.setBorder(new EmptyBorder(4, 14, 12, 14));
        add(header, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
        showContent(expanded);
    }

    static Color mutedColor() {
        return Theme.color(0x707780, 0x9DA3A8);
    }

    boolean isExpanded() {
        return content.isVisible();
    }

    void setExpanded(boolean expanded) {
        if (expanded == isExpanded()) return;
        showContent(expanded);
        onToggle.accept(expanded);
        revalidate();
        repaint();
    }

    private void showContent(boolean expanded) {
        content.setVisible(expanded);
        titleButton.setIcon(UIManager.getIcon(expanded ? "Tree.expandedIcon" : "Tree.collapsedIcon"));
        titleButton.setToolTipText(expanded ? "Hide the parameters" : "Show the parameters");
        summaryLabel.setText(expanded ? "" : summary.get());
    }
}
