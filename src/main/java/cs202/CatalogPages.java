package cs202;

import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.GridLayout;
import java.net.URI;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.ImageIcon;
import javax.swing.JOptionPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;

final class CatalogPages {
    private record Filters(List<Db.Choice> categories, List<Catalog.Release> releases) {}
    private record Prices(Db.Grid history, Db.Grid deals) {}

    private final BenchmarkApp app;

    CatalogPages(BenchmarkApp app) {
        this.app = app;
    }

    void catalog() {
        JTextField search = new JTextField(19);
        search.setToolTipText("Search model, brand or manufacturer");
        JComboBox<String> kind = new JComboBox<>(Catalog.KINDS);
        Ui.GridView table = new Ui.GridView(true, 0);
        JLabel count = Ui.label("");
        Runnable load = () -> {
            String term = search.getText().strip();
            String type = (String) kind.getSelectedItem();
            app.work("Searching catalog", () -> app.catalog.search(term, type), result -> {
                table.set(result);
                count.setText(result.rows().size() + " products");
            });
        };
        JButton apply = app.primary("Search", load);
        search.addActionListener(event -> apply.doClick());
        kind.addActionListener(event -> apply.doClick());
        JPanel filters = Ui.toolbar(Ui.label("Find hardware"), search, Ui.label("Type"), kind, apply, count);
        JPanel actions = Ui.toolbar(app.action("Open product", () -> product(table.id())),
                app.action("Compare selected", () -> app.workspacePages.compare(table.ids())),
                Ui.label("Use Ctrl or Shift to select several products."));
        JPanel content = new JPanel(new BorderLayout(0, 7));
        content.setOpaque(false);
        content.add(filters, BorderLayout.NORTH);
        content.add(table, BorderLayout.CENTER);
        content.add(actions, BorderLayout.SOUTH);
        app.page("Hardware catalog", "Find specifications, benchmark scores, pricing and reviews.", content);
        load.run();
    }

    void rankings() {
        app.work("Loading ranking filters", () -> new Filters(app.catalog.categories(), app.catalog.releases()), filters -> {
            JComboBox<Db.Choice> category = new JComboBox<>();
            category.addItem(new Db.Choice(0, "All categories"));
            filters.categories().forEach(category::addItem);
            JComboBox<Catalog.Release> release = new JComboBox<>();
            release.addItem(new Catalog.Release(0, "", "All OS releases"));
            filters.releases().forEach(release::addItem);
            JComboBox<String> kind = new JComboBox<>(Catalog.KINDS);
            Ui.GridView table = new Ui.GridView(false, 0);
            Runnable load = () -> {
                int categoryId = Ui.choice((Db.Choice) category.getSelectedItem());
                Catalog.Release os = release.getSelectedIndex() == 0 ? null : (Catalog.Release) release.getSelectedItem();
                String type = (String) kind.getSelectedItem();
                app.work("Calculating ranks", () -> app.catalog.rankings(categoryId, os, type), table::set);
            };
            JPanel filtersBar = Ui.toolbar(category, release, kind, app.primary("Apply filters", load),
                    app.action("Open product", () -> product(table.id())));
            app.page("Benchmark rankings",
                    "Scores are ranked within each test and OS release, then combined using test weights.",
                    Ui.section(filtersBar, table));
            load.run();
        });
    }

    void product(int id) {
        app.work("Loading product details", () -> app.catalog.product(id), this::showProduct);
    }

    private void showProduct(Catalog.Product product) {
        JTabbedPane tabs = new JTabbedPane();
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        product.sections().forEach((name, grid) -> {
            int[] hidden = switch (name) {
                case "Discussions", "News" -> new int[]{0};
                case "Scores" -> new int[]{8, 9};
                default -> new int[]{};
            };
            Ui.GridView view = new Ui.GridView(false, hidden);
            if (name.equals("Overview") || name.equals("Specifications")) {
                List<Object[]> fields = java.util.stream.IntStream.range(0, grid.columns().size())
                        .filter(i -> !grid.empty() && grid.rows().get(0)[i] != null)
                        .mapToObj(i -> new Object[]{Ui.humanize(grid.columns().get(i)), grid.rows().get(0)[i]})
                        .toList();
                view.set(new Db.Grid(List.of("Specification", "Value"), fields));
            } else {
                view.set(grid);
            }
            JButton action = switch (name) {
                case "Images" -> app.action("Preview image", () -> previewImage(view.selected()[2]));
                case "Discussions" -> app.action("Open thread", () ->
                        app.communityPages.thread(view.id(), (String) view.selected()[1], () -> showProduct(product)));
                case "News" -> app.action("Read article", () -> app.communityPages.article(view.id()));
                case "Firmware" -> app.action("Read changes", () -> Ui.read(app,
                        "Firmware " + view.selected()[0], Ui.display(view.selected()[3])));
                case "Known issues" -> app.action("Read issue", () -> {
                    Object[] issue = view.selected();
                    Ui.read(app, Ui.display(issue[0]), Ui.display(issue[4]) + "\n\nFixes: " + Ui.display(issue[5]));
                });
                default -> null;
            };
            tabs.addTab(name, action == null ? view : Ui.section(Ui.toolbar(action), view));
        });
        JPanel bar = Ui.toolbar(app.action("Back to catalog", () -> app.navigate("Catalog")),
                app.primary("Retail prices", () -> offers(product)),
                app.action("Member reviews", () -> app.communityPages.reviews(product)));
        app.page(product.name(), product.kind(), Ui.section(bar, tabs));
    }

    private void offers(Catalog.Product product) {
        Ui.GridView table = new Ui.GridView(false, 0);
        Runnable load = () -> app.work("Loading retailer offers", () -> app.workspace.offers(product.id()), table::set);
        JPanel toolbar = Ui.toolbar(app.action("Back to product", () -> showProduct(product)),
                app.action("Price history and deals", () -> prices(product, table.id(), (String) table.selected()[1])),
                app.action("Open retailer offer", () -> openUrl(table.selected()[7])),
                app.primary("Set price alert", () -> {
                    int member = app.member();
                    int retailer = table.id();
                    Object[] offer = table.selected();
                    String currency = (String) offer[3];
                    JTextField field = new JTextField(Ui.display(offer[2]), 12);
                    if (Ui.accept(app, "Price alert", new Ui.Form().field("Target price (" + currency + ")", field))) {
                        var target = Ui.decimal(field.getText(), "Target price", true);
                        app.save("Saving price alert", () -> {
                            app.workspace.saveAlert(member, product.id(), retailer, target);
                            return null;
                        }, () -> Ui.message(app, "Price alert", "Saved. Review your alerts on the Account page."));
                    }
                }));
        app.page("Retail prices", product.name(), Ui.section(toolbar, table));
        load.run();
    }

    private void prices(Catalog.Product product, int retailer, String name) {
        app.work("Loading price history", () -> new Prices(app.workspace.history(product.id(), retailer),
                app.workspace.deals(product.id(), retailer)), values -> {
            Ui.GridView history = new Ui.GridView(false);
            history.set(values.history());
            Ui.GridView deals = new Ui.GridView(false);
            deals.set(values.deals());
            JPanel panels = new JPanel(new GridLayout(2, 1, 0, 8));
            panels.add(Ui.section(Ui.label("Price history"), history));
            panels.add(Ui.section(Ui.label("Deals"), deals));
            app.page(name, product.name(), Ui.section(Ui.toolbar(app.action("Back to offers", () -> offers(product))), panels));
        });
    }

    static void openUrl(Object value) {
        URI uri = webUri(value);
        try {
            Desktop.getDesktop().browse(uri);
        } catch (Exception error) {
            throw new IllegalArgumentException("Open this link in your browser: " + uri, error);
        }
    }

    private void previewImage(Object value) {
        URI uri = webUri(value);
        app.work("Loading product photo", () -> {
            var connection = uri.toURL().openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            byte[] bytes;
            try (var input = connection.getInputStream()) {
                bytes = input.readNBytes(5_000_001);
            }
            if (bytes.length > 5_000_000) {
                throw new IllegalArgumentException("The image exceeds the 5 MB preview limit.");
            }
            try (var input = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
                var readers = javax.imageio.ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    throw new IllegalArgumentException("The image link does not point to a supported image.");
                }
                var reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    int sample = Math.max(1, (int) Math.ceil(Math.max(reader.getWidth(0) / 660.0,
                            reader.getHeight(0) / 470.0)));
                    var parameters = reader.getDefaultReadParam();
                    parameters.setSourceSubsampling(sample, sample, 0, 0);
                    return reader.read(0, parameters);
                } finally {
                    reader.dispose();
                }
            }
        }, image -> JOptionPane.showMessageDialog(app, new JLabel(new ImageIcon(image)),
                "Product photo", JOptionPane.PLAIN_MESSAGE));
    }

    private static URI webUri(Object value) {
        URI uri = URI.create(Ui.display(value));
        if (uri.getHost() == null || (!"https".equalsIgnoreCase(uri.getScheme())
                && !"http".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("This record has no HTTP or HTTPS link.");
        }
        return uri;
    }
}
