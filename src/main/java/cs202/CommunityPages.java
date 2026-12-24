package cs202;

import java.awt.BorderLayout;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

final class CommunityPages {
    private record ThreadChoices(List<Db.Choice> forums, List<Db.Choice> products) {}
    private record ScoreChoices(List<Db.Choice> products, List<Db.Choice> tests, List<Catalog.Release> releases) {}
    private record OfferChoices(List<Db.Choice> products, List<Db.Choice> retailers) {}

    private final BenchmarkApp app;

    CommunityPages(BenchmarkApp app) {
        this.app = app;
    }

    void reviews(Catalog.Product product) {
        Ui.GridView reviews = new Ui.GridView(false, 0);
        Runnable load = () -> app.work("Loading reviews", () -> app.community.reviews(product.id()), reviews::set);
        JPanel controls = Ui.toolbar(app.action("Back to product", () -> app.catalogPages.product(product.id())),
                app.primary("Write review", () -> writeReview(product, load)),
                app.action("Read review and comments", () -> {
                    Object[] selected = reviews.selected();
                    reviewDetail(product, (int) selected[0], (String) selected[1], (String) selected[4]);
                }),
                app.action("Vote helpful", () -> vote(reviews.id(), true, load)),
                app.action("Vote not helpful", () -> vote(reviews.id(), false, load)),
                app.action("Report review", () -> report(reviews.id())));
        app.page("Member reviews", product.name(), Ui.section(controls, reviews));
        load.run();
    }

    private void writeReview(Catalog.Product product, Runnable done) {
        int member = app.member();
        JTextField title = new JTextField(28);
        JTextArea review = Ui.area(5, "");
        JSpinner rating = new JSpinner(new SpinnerNumberModel(5, 1, 5, 1));
        Ui.Form form = new Ui.Form().field("Title", title).field("Rating out of 5", rating)
                .field("Review", new JScrollPane(review));
        if (Ui.accept(app, "Write review", form)) {
            String heading = Ui.required(title, "Title");
            String text = Ui.required(review, "Review");
            int stars = (int) rating.getValue();
            app.save("Posting review", () -> {
                app.community.review(member, product.id(), heading, text, stars);
                return null;
            }, done);
        }
    }

    private void reviewDetail(Catalog.Product product, int id, String title, String body) {
        Ui.GridView comments = new Ui.GridView(false);
        JTextArea article = Ui.area(6, body);
        article.setEditable(false);
        article.setCaretPosition(0);
        JPanel container = new JPanel(new BorderLayout(0, 8));
        container.setOpaque(false);
        container.add(new JScrollPane(article), BorderLayout.NORTH);
        container.add(comments, BorderLayout.CENTER);
        Runnable load = () -> app.work("Loading review comments", () -> app.community.comments(id), comments::set);
        JPanel toolbar = Ui.toolbar(app.action("Back to reviews", () -> reviews(product)),
                app.primary("Add comment", () -> {
                    int member = app.member();
                    String text = askText("Comment on review", "Comment");
                    if (text != null) {
                        app.save("Posting comment", () -> {
                            app.community.comment(member, id, text);
                            return null;
                        }, load);
                    }
                }), app.action("Read selected comment", () -> Ui.read(app,
                        "Comment by " + comments.selected()[0], (String) comments.selected()[1])));
        app.page(title, product.name(), Ui.section(toolbar, container));
        load.run();
    }

    private void vote(int review, boolean helpful, Runnable done) {
        int member = app.member();
        app.save("Saving vote", () -> {
            app.community.vote(member, review, helpful);
            return null;
        }, done);
    }

    private void report(int review) {
        int member = app.member();
        String reason = askText("Report review to a moderator", "Reason");
        if (reason != null) {
            app.save("Submitting report", () -> {
                app.community.report(member, review, reason);
                return null;
            }, () -> Ui.message(app, "Report submitted", "A moderator can now review your report."));
        }
    }

    void forum() {
        app.work("Loading forum sections", app.community::forums, categories -> {
            JComboBox<Db.Choice> forum = combo(categories);
            forum.insertItemAt(new Db.Choice(0, "All forum sections"), 0);
            forum.setSelectedIndex(0);
            JTextField search = new JTextField(15);
            search.setToolTipText("Search thread titles, tags and products");
            Ui.GridView threads = new Ui.GridView(false, 0);
            Runnable load = () -> {
                int id = Ui.choice((Db.Choice) forum.getSelectedItem());
                String term = search.getText().strip();
                app.work("Loading forum threads", () -> app.community.threads(id, term), threads::set);
            };
            search.addActionListener(event -> app.attempt(load));
            JPanel bar = Ui.toolbar(forum, search, app.action("Search", load),
                    app.primary("New thread", () -> createThread(app.member(), load)),
                    app.action("Open thread", () -> thread(threads.id(), (String) threads.selected()[1], this::forum)),
                    app.canModerate() ? app.action("Toggle reply lock", () -> {
                        int id = threads.id();
                        Accounts.User actor = app.user;
                        app.save("Updating thread lock", () -> {
                            app.community.toggleThread(actor, id);
                            return null;
                        }, load);
                    }) : null);
            app.page("Community forum", "Discuss benchmarks, compatibility and hardware choices.",
                    Ui.section(bar, threads));
            load.run();
        });
    }

    void thread(int threadId, String title, Runnable back) {
        Ui.GridView posts = new Ui.GridView(false);
        Runnable refresh = () -> app.work("Loading posts", () -> app.community.posts(threadId, false), posts::set);
        JPanel toolbar = Ui.toolbar(app.action("Back", back), app.primary("Reply", () -> {
            int member = app.member();
            String post = askText("Reply to thread", "Post");
            if (post != null) {
                app.save("Posting reply", () -> {
                    app.community.reply(member, threadId, post);
                    return null;
                }, refresh);
            }
        }), app.action("Read selected post", () -> Ui.read(app, "Post by " + posts.selected()[1],
                (String) posts.selected()[2])));
        app.page(title, "Forum thread", Ui.section(toolbar, posts));
        app.work("Opening thread", () -> app.community.posts(threadId, true), posts::set);
    }

    private void createThread(int member, Runnable done) {
        app.work("Loading thread form", () -> new ThreadChoices(app.community.forums(), app.catalog.products()), options -> {
            JComboBox<Db.Choice> forum = combo(options.forums());
            JTextField title = new JTextField(27);
            JTextArea body = Ui.area(5, "");
            JTextField tags = new JTextField(27);
            JList<Db.Choice> products = Ui.list(options.products());
            Ui.Form form = new Ui.Form().field("Forum section", forum).field("Title", title)
                    .field("Opening post", new JScrollPane(body)).field("Tags (comma separated)", tags)
                    .field("Related products", new JScrollPane(products));
            if (Ui.accept(app, "Create a forum thread", form)) {
                int forumId = Ui.choice((Db.Choice) forum.getSelectedItem());
                String heading = Ui.required(title, "Title");
                String text = Ui.required(body, "Opening post");
                List<String> labels = Arrays.stream(tags.getText().split(",")).map(String::strip)
                        .filter(tag -> !tag.isEmpty()).map(tag -> tag.toLowerCase(Locale.ROOT)).distinct().toList();
                List<Integer> related = WorkspacePages.ids(products);
                app.save("Creating thread", () -> {
                    app.community.createThread(member, forumId, heading, text, labels, related);
                    return null;
                }, done);
            }
        });
    }

    void news() {
        Ui.GridView articles = new Ui.GridView(false, 0);
        Runnable load = () -> app.work("Loading news", app.community::news, articles::set);
        JPanel bar = Ui.toolbar(app.action("Read selected article", () -> article(articles.id())),
                app.canAdminister() ? app.primary("Publish article", () -> publish(load)) : null);
        app.page("News", "Hardware announcements published by project administrators.", Ui.section(bar, articles));
        load.run();
    }

    void article(int id) {
        app.work("Loading article", () -> app.community.article(id), result -> {
            if (result.empty()) {
                throw new IllegalArgumentException("This article is no longer available.");
            }
            Object[] row = result.rows().get(0);
            Ui.read(app, (String) row[0], (String) row[1]);
        });
    }

    private void publish(Runnable done) {
        Accounts.User actor = app.user;
        app.work("Loading products", app.catalog::products, choices -> {
            JTextField title = new JTextField(27);
            JTextArea body = Ui.area(6, "");
            JList<Db.Choice> products = Ui.list(choices);
            Ui.Form form = new Ui.Form().field("Title", title).field("Article", new JScrollPane(body))
                    .field("Products (Ctrl or Shift)", new JScrollPane(products));
            if (Ui.accept(app, "Publish news article", form)) {
                String heading = Ui.required(title, "Title");
                String text = Ui.required(body, "Article");
                List<Integer> related = WorkspacePages.ids(products);
                app.save("Publishing article", () -> {
                    app.community.publish(actor, heading, text, related);
                    return null;
                }, done);
            }
        });
    }

    void moderation() {
        Accounts.User actor = app.user;
        Ui.GridView reports = new Ui.GridView(false, 0, 7);
        Runnable load = () -> app.work("Loading reports", () -> app.community.reports(actor), reports::set);
        JPanel toolbar = Ui.toolbar(app.action("Read report", () -> {
            Object[] row = reports.selected();
            Ui.read(app, (String) row[1], "Reported review\n" + row[7] + "\n\nReason\n" + row[3]);
        }), app.primary("Resolve report", () -> {
            int id = reports.id();
            JComboBox<String> outcome = new JComboBox<>(new String[]{"resolved", "dismissed", "hidden"});
            JTextArea notes = Ui.area(4, "");
            Ui.Form form = new Ui.Form().field("Outcome", outcome).field("Resolution note", new JScrollPane(notes));
            if (Ui.accept(app, "Handle content report", form)) {
                String status = (String) outcome.getSelectedItem();
                String text = Ui.required(notes, "Resolution note");
                app.save("Resolving report", () -> {
                    app.community.resolve(actor, id, status, text);
                    return null;
                }, load);
            }
        }));
        app.page("Moderation", "Review reported content and record an outcome.", Ui.section(toolbar, reports));
        load.run();
    }

    void administration() {
        Accounts.User actor = app.user;
        JPanel toolbar = Ui.toolbar(app.primary("Record benchmark score", () -> scoreForm(actor)),
                app.action("Record retailer price", () -> offerForm(actor)),
                app.action("Send notification", () -> noticeForm(actor)),
                app.action("Publish article", () -> publish(() -> Ui.message(app, "News", "Article published."))));
        app.page("Administration", "Manage stored scores, retail offers and announcements.",
                Ui.section(toolbar, new JPanel()));
    }

    private void scoreForm(Accounts.User actor) {
        app.work("Loading score form", () -> new ScoreChoices(app.catalog.products(),
                app.community.tests(), app.catalog.releases()), choices -> {
            JComboBox<Db.Choice> product = combo(choices.products());
            JComboBox<Db.Choice> test = combo(choices.tests());
            JComboBox<Catalog.Release> os = combo(choices.releases());
            JTextField score = new JTextField(16);
            Ui.Form form = new Ui.Form().field("Product", product).field("Benchmark test", test)
                    .field("OS release", os).field("Score", score);
            if (Ui.accept(app, "Record benchmark score", form)) {
                int productId = Ui.choice((Db.Choice) product.getSelectedItem());
                int testId = Ui.choice((Db.Choice) test.getSelectedItem());
                Catalog.Release release = (Catalog.Release) os.getSelectedItem();
                if (release == null) {
                    throw new IllegalArgumentException("Load an OS release before recording scores.");
                }
                var value = Ui.decimal(score.getText(), "Score", false);
                app.save("Recording benchmark score", () -> {
                    app.community.recordScore(actor, productId, testId, release, value);
                    return null;
                }, () -> Ui.message(app, "Benchmarks", "Score saved."));
            }
        });
    }

    private void offerForm(Accounts.User actor) {
        app.work("Loading offer form", () -> new OfferChoices(app.catalog.products(), app.community.retailers()), choices -> {
            JComboBox<Db.Choice> product = combo(choices.products());
            JComboBox<Db.Choice> retailer = combo(choices.retailers());
            JTextField price = new JTextField(15);
            JTextField url = new JTextField(24);
            JCheckBox stock = new JCheckBox("In stock", true);
            Ui.Form form = new Ui.Form().field("Product", product).field("Retailer", retailer)
                    .field("Price in retailer currency", price).field("Offer URL", url).field("Availability", stock);
            if (Ui.accept(app, "Record retailer offer", form)) {
                int productId = Ui.choice((Db.Choice) product.getSelectedItem());
                int retailerId = Ui.choice((Db.Choice) retailer.getSelectedItem());
                var value = Ui.decimal(price.getText(), "Price", true);
                String address = Ui.required(url, "Offer URL");
                java.net.URI uri = java.net.URI.create(address);
                if (uri.getHost() == null || !List.of("http", "https").contains(uri.getScheme())) {
                    throw new IllegalArgumentException("Use a valid HTTP or HTTPS offer URL.");
                }
                boolean inStock = stock.isSelected();
                app.save("Recording retailer offer", () -> {
                    app.community.recordOffer(actor, productId, retailerId, value, address, inStock);
                    return null;
                }, () -> Ui.message(app, "Retail offers", "Offer and price history saved."));
            }
        });
    }

    private void noticeForm(Accounts.User actor) {
        app.work("Loading user accounts", app.accounts::users, users -> {
            JComboBox<Db.Choice> recipient = combo(users);
            JTextArea message = Ui.area(6, "");
            if (Ui.accept(app, "Send app notification",
                    new Ui.Form().field("To", recipient).field("Message", new JScrollPane(message)))) {
                int id = Ui.choice((Db.Choice) recipient.getSelectedItem());
                String text = Ui.required(message, "Message");
                app.save("Sending notification", () -> {
                    app.accounts.sendNotification(actor, id, text);
                    return null;
                }, () -> Ui.message(app, "Notification", "Sent to the recipient’s in-app inbox."));
            }
        });
    }

    private String askText(String title, String label) {
        JTextArea field = Ui.area(5, "");
        return Ui.accept(app, title, new Ui.Form().field(label, new JScrollPane(field)))
                ? Ui.required(field, label) : null;
    }

    private static <T> JComboBox<T> combo(List<T> options) {
        JComboBox<T> combo = new JComboBox<>();
        options.forEach(combo::addItem);
        return combo;
    }
}
