package cs202;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class Accounts {
    record User(int id, String name, boolean member, boolean moderator, boolean administrator) {
        String roles() {
            return java.util.stream.Stream.of(member ? "Member" : "", moderator ? "Moderator" : "",
                    administrator ? "Administrator" : "")
                    .filter(role -> !role.isEmpty()).collect(java.util.stream.Collectors.joining(", "));
        }
    }

    private static final int ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Db db;

    Accounts(Db db) {
        this.db = db;
    }

    User signIn(String username, char[] password) throws Exception {
        try {
            return db.write(connection -> {
                var result = Db.grid(connection, """
                        SELECT u.user_id, u.username, u.password_hash, m.user_id IS NOT NULL,
                               mod.user_id IS NOT NULL, a.user_id IS NOT NULL
                        FROM app_user u LEFT JOIN member m USING(user_id)
                        LEFT JOIN moderator mod USING(user_id) LEFT JOIN administrator a USING(user_id)
                        WHERE u.username = ?
                        """, username);
                if (result.empty()) {
                    throw new IllegalArgumentException("Username or password is incorrect.");
                }
                Object[] row = result.rows().get(0);
                if (!verify(password, (String) row[2])) {
                    throw new IllegalArgumentException("Username or password is incorrect.");
                }
                int id = (int) row[0];
                Db.update(connection, "UPDATE app_user SET last_login=CURRENT_TIMESTAMP WHERE user_id=?", id);
                return new User(id, (String) row[1], (boolean) row[3], (boolean) row[4], (boolean) row[5]);
            });
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    User register(String username, String email, char[] password) throws Exception {
        try {
            if (!username.matches("[A-Za-z0-9_.-]{3,40}")) {
                throw new IllegalArgumentException("Use 3–40 letters, numbers, dots, hyphens or underscores for the username.");
            }
            if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || email.length() > 254) {
                throw new IllegalArgumentException("Enter a valid email address.");
            }
            if (password.length < 8 || password.length > 256) {
                throw new IllegalArgumentException("Use a password between 8 and 256 characters.");
            }
            String hash = hash(password);
            return db.write(connection -> {
                int id = Db.id(connection, """
                        INSERT INTO app_user(user_id,username,email,password_hash,last_login)
                        VALUES(nextval('desktop_id_seq'),?,?,?,CURRENT_TIMESTAMP) RETURNING user_id
                        """, username, email.toLowerCase(java.util.Locale.ROOT), hash);
                int plan = Db.id(connection, """
                        SELECT plan_id FROM membership_plan WHERE monthly_price=0
                        ORDER BY (name='Free') DESC, plan_id LIMIT 1
                        """);
                Db.update(connection, "INSERT INTO member(user_id,plan_id) VALUES(?,?)", id, plan);
                return new User(id, username, true, false, false);
            });
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    Db.Grid plans() throws Exception {
        return db.grid("""
                SELECT plan_id AS "ID", name AS "Plan", monthly_price AS "USD/month",
                       ad_free AS "Ad-free", COALESCE(max_saved_builds::text,'Unlimited') AS "Saved builds"
                FROM membership_plan ORDER BY monthly_price,name
                """);
    }

    Db.Grid profile(int userId) throws Exception {
        return db.grid("""
                SELECT u.username AS "Username", u.email AS "Email", u.join_date AS "Joined",
                       p.name AS "Plan", m.reputation_points AS "Reputation",
                       m.is_verified AS "Verified", m.renewal_date AS "Renewal"
                FROM app_user u LEFT JOIN member m USING(user_id)
                LEFT JOIN membership_plan p USING(plan_id) WHERE u.user_id=?
                """, userId);
    }

    Db.Grid badges(int userId) throws Exception {
        return db.grid("""
                SELECT b.name AS "Badge", b.description AS "Description", mb.earned_date AS "Earned"
                FROM member_badge mb JOIN badge b USING(badge_id) WHERE member_id=?
                ORDER BY mb.earned_date DESC,b.name
                """, userId);
    }

    void changePlan(int userId, int planId) throws Exception {
        db.write(connection -> {
            Db.id(connection, "SELECT user_id FROM member WHERE user_id=? FOR UPDATE", userId);
            Db.changed(Db.update(connection, """
                    UPDATE member m SET plan_id=p.plan_id,start_date=CURRENT_DATE,
                        renewal_date=CASE WHEN p.monthly_price>0 THEN (CURRENT_DATE+interval '1 month')::date END
                    FROM membership_plan p WHERE m.user_id=? AND p.plan_id=? AND m.plan_id<>p.plan_id
                    AND (p.max_saved_builds IS NULL OR p.max_saved_builds >=
                        (SELECT count(*) FROM pc_build WHERE member_id=m.user_id))
                    """, userId, planId), "This plan is already selected or its saved-build limit is too low.");
            return null;
        });
    }

    Db.Grid notifications(int userId) throws Exception {
        return db.grid("""
                SELECT notification_id AS "ID", type AS "Type", message AS "Message",
                       sent_at AS "Sent", is_read AS "Read"
                FROM notification WHERE user_id=? ORDER BY sent_at DESC,notification_id DESC
                """, userId);
    }

    void readNotification(int userId, int notificationId) throws Exception {
        db.change("UPDATE notification SET is_read=true WHERE notification_id=? AND user_id=?",
                notificationId, userId);
    }

    List<Db.Choice> users() throws Exception {
        return db.choices("SELECT user_id,username FROM app_user ORDER BY username");
    }

    void sendNotification(User actor, int recipient, String message) throws Exception {
        requireAdministrator(actor);
        db.change("""
                INSERT INTO notification(notification_id,user_id,message,type)
                VALUES(nextval('desktop_id_seq'),?,?,'Announcement')
                """, recipient, message);
    }

    static void requireAdministrator(User actor) {
        if (actor == null || !actor.administrator()) {
            throw new IllegalArgumentException("Administrator access is required.");
        }
    }

    private static String hash(char[] password) throws Exception {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        var encoder = Base64.getEncoder();
        return "pbkdf2-sha256$" + ITERATIONS + "$" + encoder.encodeToString(salt)
                + "$" + encoder.encodeToString(derive(password, salt, ITERATIONS));
    }

    private static boolean verify(char[] password, String encoded) throws Exception {
        String[] parts = encoded.split("\\$", -1);
        if (parts.length != 4 || !"pbkdf2-sha256".equals(parts[0])) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 100_000 || iterations > 1_000_000) {
                return false;
            }
            var decoder = Base64.getDecoder();
            return MessageDigest.isEqual(decoder.decode(parts[3]),
                    derive(password, decoder.decode(parts[2]), iterations));
        } catch (IllegalArgumentException invalidHash) {
            return false;
        }
    }

    private static byte[] derive(char[] password, byte[] salt, int iterations) throws Exception {
        PBEKeySpec key = new PBEKeySpec(password, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
        } finally {
            key.clearPassword();
        }
    }
}
