package cs202;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

final class Ui {
    static final Color BACKGROUND = new Color(0xF1F5FA);
    static final Color TEXT = new Color(0x182B42);
    static final Color MUTED = new Color(0x52677E);
    static final Color ACCENT = new Color(0x245BD1);
    static final Color BORDER = new Color(0xD6E1EF);
    static final Color WHITE = Color.WHITE;

    private Ui() {}

    static JButton button(String caption, Runnable action) {
        JButton button = new JButton(caption);
        button.setMargin(new Insets(5, 12, 5, 12));
        button.addActionListener(event -> action.run());
        return button;
    }

    static JButton primary(String caption, Runnable action) {
        JButton button = button(caption, action);
        button.setBackground(ACCENT);
        button.setForeground(WHITE);
        button.setFont(button.getFont().deriveFont(Font.BOLD));
        return button;
    }

    static JPanel toolbar(Component... components) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 7));
        panel.setOpaque(false);
        for (Component component : components) {
            if (component != null) {
                panel.add(component);
            }
        }
        return panel;
    }

    static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(MUTED);
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 7));
        return label;
    }

    static class GridView extends JPanel {
        private final JTable table = new JTable();
        private Db.Grid data = new Db.Grid(List.of(), List.of());
        private final JScrollPane scroll = new JScrollPane(table);
        private final JLabel empty = new JLabel("No records found", SwingConstants.CENTER);
        private final boolean multi;
        private final int[] hidden;

        GridView(boolean multi, int... hidden) {
            super(new BorderLayout());
            this.multi = multi;
            this.hidden = hidden;
            setBackground(WHITE);
            setBorder(BorderFactory.createLineBorder(BORDER));
            scroll.setBorder(BorderFactory.createEmptyBorder());
            empty.setForeground(MUTED);
            table.setFillsViewportHeight(true);
            table.setRowHeight(31);
            table.setIntercellSpacing(new Dimension(0, 1));
            table.setShowVerticalLines(false);
            table.setGridColor(new Color(0xEAF0F7));
            table.setSelectionBackground(new Color(0xD9E8FF));
            table.setSelectionForeground(TEXT);
            table.getTableHeader().setReorderingAllowed(false);
            table.getTableHeader().setPreferredSize(new Dimension(0, 32));
            table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
            table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
                @Override
                protected void setValue(Object value) {
                    super.setValue(display(value));
                    setToolTipText(value == null ? null : display(value));
                    setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
                }
            });
            set(data);
        }

        void set(Db.Grid grid) {
            data = grid;
            table.setModel(new AbstractTableModel() {
                public int getRowCount() { return data.rows().size(); }
                public int getColumnCount() { return data.columns().size(); }
                public String getColumnName(int column) { return humanize(data.columns().get(column)); }
                public Object getValueAt(int row, int column) { return data.rows().get(row)[column]; }
                public Class<?> getColumnClass(int column) {
                    for (Object[] row : data.rows()) {
                        if (row[column] != null) {
                            return row[column].getClass();
                        }
                    }
                    return Object.class;
                }
            });
            table.setAutoCreateRowSorter(true);
            table.setSelectionMode(multi ? ListSelectionModel.MULTIPLE_INTERVAL_SELECTION
                    : ListSelectionModel.SINGLE_SELECTION);
            for (int i = hidden.length - 1; i >= 0; i--) {
                int viewIndex = table.convertColumnIndexToView(hidden[i]);
                if (viewIndex >= 0) {
                    table.removeColumn(table.getColumnModel().getColumn(viewIndex));
                }
            }
            for (int column = 0; column < table.getColumnCount(); column++) {
                var view = table.getColumnModel().getColumn(column);
                var metrics = table.getFontMetrics(table.getFont());
                int modelIndex = view.getModelIndex();
                int width = metrics.stringWidth(table.getColumnName(column)) + 30;
                int sample = Math.min(150, grid.rows().size());
                for (int i = 0; i < sample; i++) {
                    width = Math.max(width, Math.min(240, metrics.stringWidth(display(grid.rows().get(i)[modelIndex])) + 20));
                }
                view.setPreferredWidth(Math.max(74, width));
            }
            removeAll();
            add(grid.empty() ? empty : scroll, BorderLayout.CENTER);
            revalidate();
            repaint();
        }

        void whenSelected(Runnable action) {
            table.getSelectionModel().addListSelectionListener(event -> {
                if (!event.getValueIsAdjusting() && hasSelection()) {
                    action.run();
                }
            });
        }

        boolean hasSelection() {
            return table.getSelectedRow() >= 0;
        }

        Object[] selected() {
            if (!hasSelection()) {
                throw new IllegalArgumentException("Select a row first.");
            }
            return data.rows().get(table.convertRowIndexToModel(table.getSelectedRow()));
        }

        int id() {
            return (int) selected()[0];
        }

        List<Integer> ids() {
            return Arrays.stream(table.getSelectedRows())
                    .map(table::convertRowIndexToModel).mapToObj(row -> (Integer) data.rows().get(row)[0]).toList();
        }

        Db.Grid data() {
            return data;
        }
    }

    static JPanel section(Component bar, Component content) {
        JPanel panel = new JPanel(new BorderLayout(0, 5));
        panel.setOpaque(false);
        if (bar != null) {
            panel.add(bar, BorderLayout.NORTH);
        }
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    static class Form extends JPanel {
        private int row;

        Form() {
            super(new GridBagLayout());
            setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        }

        Form field(String title, JComponent component) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = row++;
            c.anchor = GridBagConstraints.NORTHWEST;
            c.insets = new Insets(5, 4, 5, 10);
            JLabel label = label(title);
            label.setLabelFor(component);
            add(label, c);
            c.gridx = 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(5, 0, 5, 4);
            add(component, c);
            return this;
        }
    }

    static JTextArea area(int rows, String initial) {
        JTextArea area = new JTextArea(initial, rows, 35);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setMargin(new Insets(6, 7, 6, 7));
        return area;
    }

    static <T> JList<T> list(List<T> choices) {
        DefaultListModel<T> model = new DefaultListModel<>();
        model.addAll(choices);
        JList<T> list = new JList<>(model);
        list.setVisibleRowCount(Math.max(3, Math.min(8, choices.size())));
        list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        return list;
    }

    static boolean accept(Component parent, String title, Component form) {
        return JOptionPane.showConfirmDialog(parent, form, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION;
    }

    static void message(Component parent, String title, String text) {
        JOptionPane.showMessageDialog(parent, text, title, JOptionPane.INFORMATION_MESSAGE);
    }

    static void read(Component parent, String title, String text) {
        JTextArea area = area(12, text);
        area.setEditable(false);
        area.setCaretPosition(0);
        JOptionPane.showMessageDialog(parent, new JScrollPane(area), title, JOptionPane.PLAIN_MESSAGE);
    }

    static String required(javax.swing.text.JTextComponent field, String name) {
        String value = field.getText().strip();
        if (value.isEmpty()) {
            throw new IllegalArgumentException(name + " is required.");
        }
        return value;
    }

    static int choice(Db.Choice choice) {
        if (choice == null) {
            throw new IllegalArgumentException("Choose an item from the list.");
        }
        return choice.id();
    }

    static BigDecimal decimal(String input, String name, boolean price) {
        try {
            BigDecimal result = new BigDecimal(input.strip());
            if (price && (result.signum() < 0 || result.stripTrailingZeros().scale() > 2
                    || result.compareTo(new BigDecimal("1000000000000")) >= 0)) {
                throw new NumberFormatException();
            }
            return result;
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(price
                    ? name + " must be a non-negative price with up to two decimals."
                    : name + " must be a number.");
        }
    }

    static String display(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Boolean flag) {
            return flag ? "Yes" : "No";
        }
        if (value instanceof BigDecimal number) {
            return number.stripTrailingZeros().toPlainString();
        }
        return value.toString();
    }

    static String humanize(String name) {
        String plain = name.replace('_', ' ');
        return plain.isEmpty() ? plain : Character.toUpperCase(plain.charAt(0)) + plain.substring(1);
    }
}
