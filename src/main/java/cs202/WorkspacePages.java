package cs202;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

final class WorkspacePages {
    private record Comparison(Db.Grid specifications, Db.Grid scores) {}
    private record Build(Db.Grid parts, Db.Grid compatibility) {}
    private record Profile(Db.Grid details, Db.Grid plans, Db.Grid badges, Db.Grid alerts, Db.Grid notifications) {}

    private final BenchmarkApp app;

    WorkspacePages(BenchmarkApp app) {
        this.app = app;
    }

    void comparisons() {
        Ui.GridView saved = new Ui.GridView(false, 0);
        JTextField code = new JTextField(23);
        code.setToolTipText("Enter a comparison share code");
        JPanel controls = Ui.toolbar(app.primary("New comparison", this::chooseProducts),
                Ui.label("Share code"), code, app.action("Open shared comparison", () -> openComparison(code.getText())));
        if (app.user == null) {
            app.page("Comparisons", "Compare specifications and matching benchmark results.",
                    Ui.section(controls, Ui.label("Sign in to see comparisons you save to your account.")));
            return;
        }
        int userId = app.user.id();
        JPanel actions = Ui.toolbar(app.action("Open selected", () -> openComparison((String) saved.selected()[2])),
                app.action("View share code", () -> share((String) saved.selected()[2])),
                app.action("Delete saved comparison", () -> {
                    int id = saved.id();
                    if (Ui.accept(app, "Delete saved comparison", new JLabel("Delete this saved comparison?"))) {
                        app.save("Deleting comparison", () -> {
                            app.workspace.deleteComparison(userId, id);
                            return null;
                        }, this::comparisons);
                    }
                }));
        JPanel body = new JPanel(new BorderLayout(0, 6));
        body.setOpaque(false);
        body.add(controls, BorderLayout.NORTH);
        body.add(saved, BorderLayout.CENTER);
        body.add(actions, BorderLayout.SOUTH);
        app.page("Comparisons", "Open a saved comparison or share it with anyone using this database.", body);
        app.work("Loading saved comparisons", () -> app.workspace.comparisons(userId), saved::set);
    }

    private void chooseProducts() {
        app.work("Loading catalog choices", app.catalog::products, choices -> {
            JList<Db.Choice> products = Ui.list(choices);
            if (Ui.accept(app, "Select at least two products",
                    new Ui.Form().field("Products (Ctrl or Shift)", new JScrollPane(products)))) {
                compare(ids(products));
            }
        });
    }

    private void openComparison(String code) {
        if (code.isBlank()) {
            throw new IllegalArgumentException("Enter a comparison share code.");
        }
        app.work("Opening saved comparison", () -> app.workspace.openComparison(code.strip()), this::compare);
    }

    void compare(List<Integer> ids) {
        if (ids.size() < 2) {
            throw new IllegalArgumentException("Select at least two products to compare.");
        }
        app.work("Loading comparison", () -> {
            List<Catalog.Product> products = new ArrayList<>();
            for (int id : ids) {
                products.add(app.catalog.product(id));
            }
            return new Comparison(app.catalog.compare(products), app.catalog.compareScores(products));
        }, comparison -> {
            app.highlight("Comparisons");
            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Specifications", grid(comparison.specifications()));
            tabs.addTab("Benchmark scores", grid(comparison.scores()));
            JPanel bar = Ui.toolbar(app.action("Back to comparisons", this::comparisons),
                    app.primary("Save and get share code", () -> {
                        Integer userId = app.userId();
                        app.work("Saving comparison", () -> app.workspace.saveComparison(userId, ids), this::share);
                    }));
            app.page("Product comparison", ids.size() + " products. Each benchmark row uses the same test and OS release.",
                    Ui.section(bar, tabs));
        });
    }

    private void share(String code) {
        JTextField field = new JTextField(code, 34);
        field.setEditable(false);
        field.selectAll();
        Ui.accept(app, "Comparison share code", new Ui.Form().field("Copy this code", field));
    }

    void builds() {
        Integer viewer = app.userId();
        Ui.GridView table = new Ui.GridView(false, 0, 7);
        JPanel toolbar = Ui.toolbar(app.primary("New build", () -> buildForm(app.member(), null)),
                app.action("View parts", () -> buildDetails(table.id(), (String) table.selected()[1])),
                app.action("Edit my build", () -> {
                    int member = app.member();
                    Object[] row = table.selected();
                    ownBuild(member, row);
                    buildForm(member, row);
                }),
                app.action("Delete my build", () -> {
                    int member = app.member();
                    Object[] row = table.selected();
                    ownBuild(member, row);
                    if (Ui.accept(app, "Delete build", new JLabel("Delete " + row[1] + "?"))) {
                        app.save("Deleting build", () -> {
                            app.workspace.deleteBuild(member, (int) row[0]);
                            return null;
                        }, this::builds);
                    }
                }));
        app.page("PC builds", "Browse public parts lists, or sign in to plan and share your own build.",
                Ui.section(toolbar, table));
        app.work("Loading builds", () -> app.workspace.builds(viewer), table::set);
    }

    private void buildDetails(int id, String name) {
        Integer viewer = app.userId();
        app.work("Checking build", () -> new Build(app.workspace.buildParts(id, viewer),
                app.workspace.compatibility(id, viewer)), build -> {
            BigDecimal total = BigDecimal.ZERO;
            int unpriced = 0;
            for (Object[] row : build.parts().rows()) {
                if (row[5] instanceof BigDecimal subtotal) {
                    total = total.add(subtotal);
                } else {
                    unpriced += (int) row[3];
                }
            }
            String estimate = "Priced parts total: USD " + total.setScale(2).toPlainString()
                    + (unpriced == 0 ? "" : "  |  Units without an in-stock price: " + unpriced);
            JTabbedPane tabs = new JTabbedPane();
            Ui.GridView parts = new Ui.GridView(false, 0);
            parts.set(build.parts());
            tabs.addTab("Parts and pricing", Ui.section(Ui.toolbar(Ui.label(estimate),
                    app.action("Open product", () -> app.catalogPages.product(parts.id()))), parts));
            String checks = build.compatibility().empty() ? "No mismatches detected in the stored compatibility data."
                    : "Review these mismatches before choosing parts.";
            tabs.addTab("Compatibility", Ui.section(Ui.toolbar(Ui.label(checks)), grid(build.compatibility())));
            app.page(name, "Build details", Ui.section(Ui.toolbar(app.action("Back to builds", this::builds)), tabs));
        });
    }

    private static void ownBuild(int member, Object[] row) {
        if (member != (int) row[7]) {
            throw new IllegalArgumentException("You can manage only your own builds.");
        }
    }

    private void buildForm(int member, Object[] current) {
        app.work("Loading build choices", () -> {
            Map<Integer, Integer> existing = current == null ? Map.of()
                    : app.workspace.buildParts((int) current[0], member).rows().stream()
                        .collect(Collectors.toMap(row -> (Integer) row[0], row -> (Integer) row[3]));
            return new BuildForm(app.catalog.products(), existing);
        }, values -> showBuildForm(member, current, values));
    }

    private record BuildForm(List<Db.Choice> products, Map<Integer, Integer> quantities) {}

    private void showBuildForm(int member, Object[] current, BuildForm values) {
        JTextField name = new JTextField(current == null ? "" : Ui.display(current[1]), 24);
        JTextField purpose = new JTextField(current == null ? "" : Ui.display(current[3]), 24);
        JCheckBox share = new JCheckBox("Visible on the public Builds page", current != null && (boolean) current[4]);
        DefaultTableModel model = new DefaultTableModel(new Object[]{"Product", "Quantity"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 1;
            }
        };
        for (Db.Choice choice : values.products()) {
            model.addRow(new Object[]{choice, values.quantities().getOrDefault(choice.id(), 0)});
        }
        JTable parts = new JTable(model);
        parts.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        parts.setAutoCreateRowSorter(true);
        parts.setRowHeight(24);
        parts.getColumnModel().getColumn(0).setPreferredWidth(300);
        parts.getColumnModel().getColumn(1).setPreferredWidth(65);
        JScrollPane scroll = new JScrollPane(parts);
        scroll.setPreferredSize(new Dimension(390, 240));
        Ui.Form form = new Ui.Form().field("Name", name).field("Purpose", purpose).field("Visibility", share)
                .field("Parts (edit quantities)", scroll);
        String title = current == null ? "Create PC build" : "Edit PC build";
        if (!Ui.accept(app, title, form)) {
            return;
        }
        if (parts.isEditing()) {
            parts.getCellEditor().stopCellEditing();
        }
        List<Workspace.Part> selected = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            Db.Choice product = (Db.Choice) model.getValueAt(row, 0);
            int quantity;
            try {
                quantity = Integer.parseInt(model.getValueAt(row, 1).toString().strip());
                if (quantity < 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("Enter a non-negative whole quantity for " + product.label() + ".");
            }
            if (quantity > 0) {
                selected.add(new Workspace.Part(product.id(), quantity));
            }
        }
        String buildName = Ui.required(name, "Name");
        String use = purpose.getText().strip();
        boolean isPublic = share.isSelected();
        app.save("Saving build", () -> {
            if (current == null) {
                app.workspace.createBuild(member, buildName, use, isPublic, selected);
            } else {
                app.workspace.editBuild(member, (int) current[0], buildName, use, isPublic, selected);
            }
            return null;
        }, this::builds);
    }

    void account() {
        if (app.user == null) {
            app.page("Account", "Sign in or register to manage reviews, builds and price alerts.",
                    Ui.section(Ui.toolbar(app.primary("Sign in / Register", app::login)), new JPanel()));
            return;
        }
        int id = app.user.id();
        boolean member = app.user.member();
        app.work("Loading account", () -> new Profile(app.accounts.profile(id), app.accounts.plans(),
                app.accounts.badges(id), app.workspace.alerts(id), app.accounts.notifications(id)), profile -> {
            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Profile", grid(profile.details()));
            Ui.GridView inbox = new Ui.GridView(false, 0);
            inbox.set(profile.notifications());
            tabs.addTab("Notifications", Ui.section(Ui.toolbar(
                    app.action("Read message", () -> {
                        Object[] row = inbox.selected();
                        Ui.read(app, (String) row[1], (String) row[2]);
                        markRead(id, (int) row[0], inbox);
                    }), app.action("Mark as read", () -> markRead(id, inbox.id(), inbox))), inbox));
            if (member) {
                Ui.GridView plans = new Ui.GridView(false, 0);
                plans.set(profile.plans());
                tabs.addTab("Membership plans", Ui.section(Ui.toolbar(app.primary("Switch to selected plan", () -> {
                    int plan = plans.id();
                    if (Ui.accept(app, "Switch membership plan",
                            new JLabel("Switch your project account to " + plans.selected()[1] + "?"))) {
                        app.save("Updating membership", () -> {
                            app.accounts.changePlan(id, plan);
                            return null;
                        }, this::account);
                    }
                })), plans));
                tabs.addTab("Badges", grid(profile.badges()));
                Ui.GridView alerts = new Ui.GridView(false, 0, 1);
                alerts.set(profile.alerts());
                tabs.addTab("Price alerts", Ui.section(Ui.toolbar(app.action("Remove alert", () -> {
                    Object[] row = alerts.selected();
                    if (Ui.accept(app, "Remove alert", new JLabel("Remove the alert for " + row[2] + "?"))) {
                        app.work("Removing alert", () -> {
                            app.workspace.removeAlert(id, (int) row[0], (int) row[1]);
                            return app.workspace.alerts(id);
                        }, alerts::set);
                    }
                })), alerts));
            }
            app.page("Account", app.user.name() + "  /  " + app.user.roles(), tabs);
        });
    }

    private void markRead(int id, int notification, Ui.GridView inbox) {
        app.work("Marking notification as read", () -> {
            app.accounts.readNotification(id, notification);
            return app.accounts.notifications(id);
        }, inbox::set);
    }

    static List<Integer> ids(JList<Db.Choice> list) {
        return list.getSelectedValuesList().stream().map(Db.Choice::id).toList();
    }

    static Ui.GridView grid(Db.Grid value) {
        Ui.GridView table = new Ui.GridView(false);
        table.set(value);
        return table;
    }
}
