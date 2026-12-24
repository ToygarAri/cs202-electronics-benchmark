package cs202;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;

public final class BenchmarkApp extends JFrame {
    private static final Color NAVY = new Color(0x122743);
    private static final Color NAV_TEXT = new Color(0xDFE9F9);
    private static final Color NAV_ACTIVE = new Color(0x294B7F);

    private final JPanel navigation = new JPanel();
    private final JPanel host = new JPanel(new BorderLayout());
    private final JLabel status = Ui.label("Ready");
    private final JLabel identity = new JLabel();
    private final java.util.Map<String, JButton> navButtons = new java.util.LinkedHashMap<>();
    private boolean busy;

    Accounts.User user;
    Accounts accounts;
    Catalog catalog;
    Workspace workspace;
    Community community;
    final CatalogPages catalogPages = new CatalogPages(this);
    final WorkspacePages workspacePages = new WorkspacePages(this);
    final CommunityPages communityPages = new CommunityPages(this);

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
            } catch (Exception ignored) {
                // The platform look and feel still supports every screen.
            }
            new BenchmarkApp().open();
        });
    }

    BenchmarkApp() {
        super("Electronics Benchmark");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(970, 650));
        setSize(1240, 790);
        setLocationRelativeTo(null);

        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(Ui.BACKGROUND);
        shell.add(navigation, BorderLayout.WEST);
        JPanel main = new JPanel(new BorderLayout(0, 10));
        main.setOpaque(false);
        main.setBorder(BorderFactory.createEmptyBorder(17, 22, 13, 22));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel context = Ui.label("CS 202  /  Database Project");
        context.setFont(context.getFont().deriveFont(Font.BOLD, 12f));
        top.add(context, BorderLayout.WEST);
        identity.setForeground(Ui.TEXT);
        identity.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 7));
        top.add(identity, BorderLayout.EAST);
        host.setOpaque(false);
        main.add(top, BorderLayout.NORTH);
        main.add(host, BorderLayout.CENTER);
        main.add(status, BorderLayout.SOUTH);
        shell.add(main, BorderLayout.CENTER);
        setContentPane(shell);
        page("Connect to PostgreSQL", "Loading the local database connection.", new JPanel());
    }

    private void open() {
        setVisible(true);
        connect(env("BENCHMARK_DB_URL", "jdbc:postgresql://localhost:5432/benchmark"),
                env("BENCHMARK_DB_USER", "postgres"), env("BENCHMARK_DB_PASSWORD", "").toCharArray(), false);
    }

    void use(Db database) {
        accounts = new Accounts(database);
        catalog = new Catalog(database);
        workspace = new Workspace(database);
        community = new Community(database);
        user = null;
        buildNav();
        navigate("Catalog");
    }

    private void connect(String url, String username, char[] password, boolean showError) {
        Db database = new Db(url, username, password);
        Arrays.fill(password, '\0');
        work("Connecting to PostgreSQL", () -> {
            database.grid("SELECT product_id FROM catalog_product LIMIT 1");
            return database;
        }, this::use, error -> {
            if (showError) {
                showError(error);
            }
            connectionPage(url, username, error);
        });
    }

    private void connectionPage(String url, String username, Throwable error) {
        JTextField address = new JTextField(url, 33);
        JTextField login = new JTextField(username, 24);
        JPasswordField password = new JPasswordField(24);
        JButton enter = Ui.primary("Connect", () -> attempt(() ->
                connect(Ui.required(address, "JDBC URL"), Ui.required(login, "Database user"),
                        password.getPassword(), true)));
        password.addActionListener(event -> enter.doClick());
        Ui.Form form = new Ui.Form().field("JDBC URL", address).field("Database user", login)
                .field("Database password", password).field("", enter);
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.add(form, BorderLayout.NORTH);
        panel.add(Ui.label("Apply database/benchmark.sql and database/application.sql before connecting."),
                BorderLayout.CENTER);
        page("Connect to PostgreSQL", message(error), panel);
        getRootPane().setDefaultButton(enter);
    }

    private void buildNav() {
        navigation.removeAll();
        navButtons.clear();
        navigation.setLayout(new BoxLayout(navigation, BoxLayout.Y_AXIS));
        navigation.setBackground(NAVY);
        navigation.setPreferredSize(new Dimension(204, 0));
        navigation.setBorder(BorderFactory.createEmptyBorder(24, 16, 20, 16));
        JLabel brand = new JLabel("<html>Electronics<br>Benchmark</html>");
        brand.setFont(brand.getFont().deriveFont(Font.BOLD, 22f));
        brand.setForeground(Color.WHITE);
        brand.setAlignmentX(Component.LEFT_ALIGNMENT);
        navigation.add(brand);
        navigation.add(Box.createVerticalStrut(24));
        for (String name : new String[]{"Catalog","Rankings","Comparisons","Builds","Forum","News","Account"}) {
            addNav(name);
        }
        if (user != null && user.moderator()) {
            addNav("Moderation");
        }
        if (user != null && user.administrator()) {
            addNav("Administration");
        }
        navigation.add(Box.createVerticalGlue());
        JButton account = navButton(user == null ? "Sign in / Register" : "Sign out");
        account.addActionListener(event -> {
            if (busy) {
                return;
            }
            if (user == null) {
                login();
            } else {
                user = null;
                buildNav();
                navigate("Catalog");
            }
        });
        navigation.add(account);
        identity.setText(user == null ? "Guest" : user.name() + "  /  " + user.roles());
        getRootPane().setDefaultButton(null);
        navigation.revalidate();
        navigation.repaint();
    }

    private void addNav(String name) {
        JButton button = navButton(name);
        button.addActionListener(event -> navigate(name));
        navButtons.put(name, button);
        navigation.add(button);
        navigation.add(Box.createVerticalStrut(3));
    }

    private JButton navButton(String title) {
        JButton button = new JButton(title);
        button.setHorizontalAlignment(JButton.LEFT);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        button.setPreferredSize(new Dimension(170, 38));
        button.setBorder(BorderFactory.createEmptyBorder(7, 11, 7, 8));
        button.setForeground(NAV_TEXT);
        button.setBackground(NAVY);
        button.setOpaque(true);
        return button;
    }

    void navigate(String name) {
        if (busy) {
            return;
        }
        highlight(name);
        switch (name) {
            case "Catalog" -> catalogPages.catalog();
            case "Rankings" -> catalogPages.rankings();
            case "Comparisons" -> workspacePages.comparisons();
            case "Builds" -> workspacePages.builds();
            case "Forum" -> communityPages.forum();
            case "News" -> communityPages.news();
            case "Account" -> workspacePages.account();
            case "Moderation" -> communityPages.moderation();
            case "Administration" -> communityPages.administration();
            default -> throw new IllegalArgumentException("Unknown page.");
        }
    }

    void highlight(String name) {
        navButtons.forEach((label, button) -> button.setBackground(label.equals(name) ? NAV_ACTIVE : NAVY));
    }

    void page(String title, String subtitle, JComponent content) {
        JPanel heading = new JPanel(new GridLayout(0, 1, 0, 3));
        heading.setOpaque(false);
        heading.setBorder(BorderFactory.createEmptyBorder(8, 0, 12, 0));
        JLabel h1 = new JLabel(title);
        h1.setForeground(Ui.TEXT);
        h1.setFont(h1.getFont().deriveFont(Font.BOLD, 29f));
        heading.add(h1);
        if (!subtitle.isBlank()) {
            heading.add(Ui.label(subtitle));
        }
        host.removeAll();
        host.add(heading, BorderLayout.NORTH);
        host.add(content, BorderLayout.CENTER);
        host.revalidate();
        host.repaint();
    }

    JButton action(String title, Runnable action) {
        return Ui.button(title, () -> attempt(action));
    }

    JButton primary(String title, Runnable action) {
        return Ui.primary(title, () -> attempt(action));
    }

    void attempt(Runnable action) {
        if (!busy) {
            try {
                action.run();
            } catch (RuntimeException error) {
                showError(error);
            }
        }
    }

    void login() {
        Object[] options = {"Sign in", "Register", "Cancel"};
        JTextField name = new JTextField(22);
        JPasswordField password = new JPasswordField(22);
        Ui.Form form = new Ui.Form().field("Username", name).field("Password", password);
        int option = JOptionPane.showOptionDialog(this, form, "Your account", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
        if (option == 0) {
            attempt(() -> {
                String username = Ui.required(name, "Username");
                char[] pass = password.getPassword();
                work("Signing in", () -> accounts.signIn(username, pass), this::authenticated);
            });
        } else if (option == 1) {
            password.setText("");
            register(name);
        }
        password.setText("");
    }

    private void register(JTextField name) {
        JTextField email = new JTextField(22);
        JPasswordField password = new JPasswordField(22);
        Ui.Form form = new Ui.Form().field("Username", name).field("Email", email).field("Password", password);
        if (Ui.accept(this, "Register a member account", form)) {
            attempt(() -> {
                String username = Ui.required(name, "Username");
                String address = Ui.required(email, "Email");
                char[] pass = password.getPassword();
                work("Creating member account", () -> accounts.register(username, address, pass), this::authenticated);
            });
        }
        password.setText("");
    }

    private void authenticated(Accounts.User actor) {
        user = actor;
        buildNav();
        navigate("Account");
    }

    int member() {
        if (user == null || !user.member()) {
            throw new IllegalArgumentException("Sign in with a member account to perform this action.");
        }
        return user.id();
    }

    Integer userId() {
        return user == null ? null : user.id();
    }

    boolean canModerate() {
        return user != null && user.moderator();
    }

    boolean canAdminister() {
        return user != null && user.administrator();
    }

    <T> void work(String label, Callable<T> task, Consumer<T> done) {
        work(label, task, done, this::showError);
    }

    void save(String label, Callable<Void> task, Runnable done) {
        work(label, task, ignored -> done.run());
    }

    private <T> void work(String label, Callable<T> task, Consumer<T> done, Consumer<Throwable> failure) {
        if (busy) {
            return;
        }
        busy = true;
        status.setText(label + "…");
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                busy = false;
                status.setText("Ready");
                setCursor(Cursor.getDefaultCursor());
                try {
                    done.accept(get());
                } catch (ExecutionException error) {
                    failure.accept(error.getCause());
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    failure.accept(error);
                } catch (RuntimeException error) {
                    failure.accept(error);
                }
            }
        }.execute();
    }

    private void showError(Throwable error) {
        status.setText(message(error));
        JOptionPane.showMessageDialog(this, message(error), "Electronics Benchmark", JOptionPane.ERROR_MESSAGE);
    }

    private static String message(Throwable error) {
        if (error instanceof SQLException sql) {
            return switch (sql.getSQLState() == null ? "" : sql.getSQLState()) {
                case "23505" -> "A record with that username, email, or key already exists.";
                case "23503" -> "A related record is missing or this record is still in use.";
                case "23514" -> "One of the values does not meet a database rule.";
                default -> sql.getMessage();
            };
        }
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null ? defaultValue : value;
    }
}
