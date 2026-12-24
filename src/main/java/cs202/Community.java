package cs202;

import java.math.BigDecimal;
import java.util.List;

final class Community {
    private final Db db;

    Community(Db db) {
        this.db = db;
    }

    Db.Grid reviews(int product) throws Exception {
        return db.grid("""
                SELECT r.review_id AS "ID",r.title AS "Title",u.username AS "Member",r.rating AS "Rating / 5",
                    r.body AS "Review",r.posted_date AS "Posted",
                    (SELECT count(*) FROM review_vote v WHERE v.review_id=r.review_id AND v.is_helpful)
                        AS "Helpful votes"
                FROM review r JOIN app_user u ON u.user_id=r.member_id
                WHERE r.product_id=? AND r.hidden_at IS NULL
                ORDER BY r.posted_date DESC,r.review_id DESC
                """, product);
    }

    Db.Grid comments(int review) throws Exception {
        return db.grid("""
                SELECT u.username AS "Member",c.body AS "Comment",c.posted_at AS "Posted"
                FROM review_comment c JOIN app_user u ON u.user_id=c.member_id
                WHERE c.review_id=? ORDER BY c.comment_no
                """, review);
    }

    void review(int member, int product, String title, String body, int rating) throws Exception {
        db.change("""
                INSERT INTO review(review_id,member_id,product_id,title,body,rating)
                VALUES(nextval('desktop_id_seq'),?,?,?,?,?)
                """, member, product, title, body, rating);
    }

    void comment(int member, int review, String body) throws Exception {
        db.write(connection -> {
            Db.id(connection, "SELECT review_id FROM review WHERE review_id=? FOR UPDATE", review);
            Db.update(connection, """
                    INSERT INTO review_comment(review_id,comment_no,member_id,body)
                    SELECT ?,COALESCE(max(comment_no),0)+1,?,? FROM review_comment WHERE review_id=?
                    """, review, member, body, review);
            return null;
        });
    }

    void vote(int member, int review, boolean helpful) throws Exception {
        db.change("""
                INSERT INTO review_vote(member_id,review_id,is_helpful) VALUES(?,?,?)
                ON CONFLICT(member_id,review_id) DO UPDATE SET
                    is_helpful=excluded.is_helpful,voted_at=CURRENT_TIMESTAMP
                """, member, review, helpful);
    }

    void report(int member, int review, String reason) throws Exception {
        db.change("""
                INSERT INTO content_report(report_id,member_id,review_id,reason,status)
                VALUES(nextval('desktop_id_seq'),?,?,?,'open')
                """, member, review, reason);
    }

    Db.Grid reports(Accounts.User actor) throws Exception {
        requireModerator(actor);
        return db.grid("""
                SELECT r.report_id AS "ID",v.title AS "Review",u.username AS "Reported by",
                    r.reason AS "Reason",r.status AS "Status",r.created_at AS "Reported",
                    r.resolution_note AS "Resolution",v.body AS "Reported text"
                FROM content_report r JOIN review v USING(review_id)
                JOIN app_user u ON u.user_id=r.member_id ORDER BY (r.handled_at IS NULL) DESC,r.created_at DESC
                """);
    }

    void resolve(Accounts.User actor, int report, String status, String note) throws Exception {
        requireModerator(actor);
        db.write(connection -> {
            Db.changed(Db.update(connection, """
                    UPDATE content_report SET status=?,resolution_note=?,moderator_id=?,
                        handled_at=CURRENT_TIMESTAMP WHERE report_id=? AND handled_at IS NULL
                    """, status, note, actor.id(), report), "This report has already been handled.");
            if (status.equals("hidden")) {
                Db.update(connection, """
                        UPDATE review v SET hidden_at=CURRENT_TIMESTAMP,hidden_by=?
                        FROM content_report r WHERE r.report_id=? AND r.review_id=v.review_id
                        """, actor.id(), report);
            }
            Db.update(connection, "UPDATE moderator SET actions_count=actions_count+1 WHERE user_id=?", actor.id());
            return null;
        });
    }

    List<Db.Choice> forums() throws Exception {
        return db.choices("SELECT forum_id,name FROM forum_category ORDER BY display_order,name");
    }

    Db.Grid threads(int forum, String search) throws Exception {
        return db.grid("""
                SELECT f.thread_id AS "ID",f.title AS "Thread",c.name AS "Forum",u.username AS "Started by",
                    tags.names AS "Tags",parts.names AS "Products",f.created_at AS "Created",
                    f.is_locked AS "Locked",f.view_count AS "Views"
                FROM forum_thread f JOIN forum_category c USING(forum_id)
                JOIN app_user u ON u.user_id=f.member_id
                LEFT JOIN LATERAL (
                    SELECT string_agg(t.name,', ' ORDER BY t.name) AS names
                    FROM thread_tag tt JOIN tag t USING(tag_id) WHERE tt.thread_id=f.thread_id
                ) tags ON true
                LEFT JOIN LATERAL (
                    SELECT string_agg(p.model_name,', ' ORDER BY p.model_name) AS names
                    FROM thread_product tp JOIN product p USING(product_id) WHERE tp.thread_id=f.thread_id
                ) parts ON true
                WHERE (?=0 OR f.forum_id=?) AND
                    strpos(lower(concat_ws(' ',f.title,tags.names,parts.names)),lower(?))>0
                ORDER BY f.created_at DESC,f.thread_id DESC
                """, forum, forum, search);
    }

    Db.Grid posts(int thread, boolean countView) throws Exception {
        if (countView) {
            db.change("UPDATE forum_thread SET view_count=view_count+1 WHERE thread_id=?", thread);
        }
        return db.grid("""
                SELECT f.post_no AS "#",u.username AS "Member",f.body AS "Post",
                    f.posted_at AS "Posted",f.edited_at AS "Edited"
                FROM forum_post f JOIN app_user u ON u.user_id=f.member_id WHERE thread_id=? ORDER BY f.post_no
                """, thread);
    }

    void createThread(int member, int forum, String title, String body, List<String> tags, List<Integer> products)
            throws Exception {
        db.write(connection -> {
            int thread = Db.id(connection, """
                    INSERT INTO forum_thread(thread_id,forum_id,member_id,title)
                    VALUES(nextval('desktop_id_seq'),?,?,?) RETURNING thread_id
                    """, forum, member, title);
            Db.update(connection, "INSERT INTO forum_post(thread_id,post_no,member_id,body) VALUES(?,1,?,?)",
                    thread, member, body);
            for (String tag : tags.stream().distinct().sorted().toList()) {
                int tagId = Db.id(connection, """
                        INSERT INTO tag(tag_id,name) VALUES(nextval('desktop_id_seq'),?)
                        ON CONFLICT(name) DO UPDATE SET name=excluded.name RETURNING tag_id
                        """, tag);
                Db.update(connection, "INSERT INTO thread_tag VALUES(?,?)", thread, tagId);
            }
            for (int product : products) {
                Db.update(connection, "INSERT INTO thread_product VALUES(?,?)", thread, product);
            }
            return null;
        });
    }

    void reply(int member, int thread, String body) throws Exception {
        db.write(connection -> {
            var result = Db.grid(connection, "SELECT is_locked FROM forum_thread WHERE thread_id=? FOR UPDATE", thread);
            if (result.empty() || (boolean) result.rows().get(0)[0]) {
                throw new IllegalArgumentException("This thread is closed for replies.");
            }
            Db.update(connection, """
                    INSERT INTO forum_post(thread_id,post_no,member_id,body)
                    SELECT ?,COALESCE(max(post_no),0)+1,?,? FROM forum_post WHERE thread_id=?
                    """, thread, member, body, thread);
            return null;
        });
    }

    void toggleThread(Accounts.User actor, int thread) throws Exception {
        requireModerator(actor);
        db.write(connection -> {
            Db.changed(Db.update(connection, """
                    UPDATE forum_thread t SET is_locked=NOT t.is_locked WHERE t.thread_id=?
                    AND EXISTS (SELECT 1 FROM forum_moderator m
                        WHERE m.forum_id=t.forum_id AND m.moderator_id=?)
                    """, thread, actor.id()), "You can manage only your assigned forum sections.");
            Db.update(connection, "UPDATE moderator SET actions_count=actions_count+1 WHERE user_id=?", actor.id());
            return null;
        });
    }

    Db.Grid news() throws Exception {
        return db.grid("""
                SELECT n.article_id AS "ID",n.title AS "Title",u.username AS "Published by",
                    n.publish_date AS "Published",string_agg(p.model_name,', ' ORDER BY p.model_name) AS "Products"
                FROM news_article n JOIN app_user u ON u.user_id=n.administrator_id
                LEFT JOIN article_product a USING(article_id) LEFT JOIN product p USING(product_id)
                GROUP BY n.article_id,u.username ORDER BY n.publish_date DESC,n.article_id DESC
                """);
    }

    Db.Grid article(int id) throws Exception {
        return db.grid("SELECT title AS \"Title\",body AS \"Article\" FROM news_article WHERE article_id=?", id);
    }

    void publish(Accounts.User actor, String title, String body, List<Integer> products) throws Exception {
        Accounts.requireAdministrator(actor);
        if (products.isEmpty()) {
            throw new IllegalArgumentException("Select at least one product for the article.");
        }
        db.write(connection -> {
            int article = Db.id(connection, """
                    INSERT INTO news_article(article_id,administrator_id,title,body)
                    VALUES(nextval('desktop_id_seq'),?,?,?) RETURNING article_id
                    """, actor.id(), title, body);
            for (int product : products) {
                Db.update(connection, "INSERT INTO article_product VALUES(?,?)", article, product);
            }
            return null;
        });
    }

    List<Db.Choice> tests() throws Exception {
        return db.choices("""
                SELECT test_id,c.name || ' / ' || t.name || ' (' || t.unit || ')'
                FROM benchmark_test t JOIN test_category c USING(category_id) ORDER BY c.name,t.name
                """);
    }

    List<Db.Choice> retailers() throws Exception {
        return db.choices("SELECT retailer_id,name || ' (' || trim(currency_code) || ')' FROM retailer ORDER BY name");
    }

    void recordScore(Accounts.User actor, int product, int test, Catalog.Release release, BigDecimal score)
            throws Exception {
        Accounts.requireAdministrator(actor);
        db.change("""
                INSERT INTO scores(product_id,test_id,os_id,version,score_value) VALUES(?,?,?,?,?)
                ON CONFLICT(product_id,test_id,os_id,version) DO UPDATE SET score_value=excluded.score_value
                """, product, test, release.osId(), release.version(), score);
    }

    void recordOffer(Accounts.User actor, int product, int retailer, BigDecimal price, String url, boolean stock)
            throws Exception {
        Accounts.requireAdministrator(actor);
        db.write(connection -> {
            Db.update(connection, """
                    INSERT INTO offer(product_id,retailer_id,price,product_url,in_stock) VALUES(?,?,?,?,?)
                    ON CONFLICT(retailer_id,product_id) DO UPDATE SET price=excluded.price,
                        product_url=excluded.product_url,in_stock=excluded.in_stock,last_checked=CURRENT_TIMESTAMP
                    """, product, retailer, price, url, stock);
            Db.update(connection, """
                    INSERT INTO price_history(price_record_id,retailer_id,product_id,price,in_stock)
                    VALUES(nextval('desktop_id_seq'),?,?,?,?)
                    """, retailer, product, price, stock);
            return null;
        });
    }

    private static void requireModerator(Accounts.User actor) {
        if (actor == null || !actor.moderator()) {
            throw new IllegalArgumentException("Moderator access is required.");
        }
    }
}
