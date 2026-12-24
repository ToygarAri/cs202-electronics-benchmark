package cs202;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

final class Workspace {
    record Part(int productId, int quantity) {}

    private final Db db;

    Workspace(Db db) {
        this.db = db;
    }

    Db.Grid offers(int product) throws Exception {
        return db.grid("""
                SELECT o.retailer_id AS "ID",r.name AS "Retailer",o.price AS "Price",
                    trim(r.currency_code) AS "Currency",round(o.price*c.rate_to_usd,2) AS "USD",
                    o.in_stock AS "In stock",o.last_checked AS "Last checked",o.product_url AS "Offer URL"
                FROM offer o JOIN retailer r USING(retailer_id) JOIN currency c USING(currency_code)
                WHERE o.product_id=? ORDER BY o.in_stock DESC,o.price*c.rate_to_usd,r.name
                """, product);
    }

    Db.Grid history(int product, int retailer) throws Exception {
        return db.grid("""
                SELECT h.recorded_date AS "Recorded",h.price AS "Price",trim(r.currency_code) AS "Currency",
                    h.in_stock AS "In stock"
                FROM price_history h JOIN retailer r USING(retailer_id)
                WHERE h.product_id=? AND h.retailer_id=? ORDER BY h.recorded_date DESC
                """, product, retailer);
    }

    Db.Grid deals(int product, int retailer) throws Exception {
        return db.grid("""
                SELECT title AS "Deal",discount_pct AS "Discount %",start_date AS "Start",
                    end_date AS "End",coupon_code AS "Coupon",
                    CURRENT_DATE BETWEEN start_date AND end_date AS "Active"
                FROM deal WHERE product_id=? AND retailer_id=? ORDER BY start_date DESC,deal_id DESC
                """, product, retailer);
    }

    void saveAlert(int member, int product, int retailer, BigDecimal target) throws Exception {
        db.write(connection -> {
            Db.id(connection, "SELECT product_id FROM offer WHERE product_id=? AND retailer_id=? FOR UPDATE",
                    product, retailer);
            Db.update(connection, """
                    INSERT INTO price_alert (member_id,product_id,retailer_id,target_price)
                    VALUES(?,?,?,?) ON CONFLICT(member_id,retailer_id,product_id) DO UPDATE
                        SET target_price=excluded.target_price,is_active=true
                    """, member, product, retailer, target);
            return null;
        });
    }

    Db.Grid alerts(int member) throws Exception {
        return db.grid("""
                SELECT o.product_id AS "Product ID",o.retailer_id AS "Retailer ID",p.model_name AS "Product",
                    r.name AS "Retailer",a.target_price AS "Target",o.price AS "Current price",
                    trim(r.currency_code) AS "Currency",a.is_active AS "Active",
                    a.is_active AND o.in_stock AND o.price<=a.target_price AS "Target reached"
                FROM price_alert a JOIN offer o USING(product_id,retailer_id)
                JOIN retailer r USING(retailer_id) JOIN product p USING(product_id)
                WHERE a.member_id=? ORDER BY p.model_name,r.name
                """, member);
    }

    void removeAlert(int member, int product, int retailer) throws Exception {
        db.change("DELETE FROM price_alert WHERE member_id=? AND product_id=? AND retailer_id=?",
                member, product, retailer);
    }

    String saveComparison(Integer user, List<Integer> products) throws Exception {
        if (products.stream().distinct().count() < 2) {
            throw new IllegalArgumentException("Select at least two distinct products.");
        }
        String code = "comparison-" + UUID.randomUUID();
        db.write(connection -> {
            int id = Db.id(connection, """
                    INSERT INTO comparison(comparison_id,user_id,share_url)
                    VALUES(nextval('desktop_id_seq'),?,?) RETURNING comparison_id
                    """, user, code);
            for (int i = 0; i < products.size(); i++) {
                Db.update(connection, "INSERT INTO comparison_product VALUES(?,?,?)", id, products.get(i), i + 1);
            }
            return null;
        });
        return code;
    }

    Db.Grid comparisons(int user) throws Exception {
        return db.grid("""
                SELECT c.comparison_id AS "ID",string_agg(p.model_name, ' vs ' ORDER BY x.display_position) AS "Products",
                    c.share_url AS "Share code",c.created_at AS "Created",c.view_count AS "Views"
                FROM comparison c JOIN comparison_product x USING(comparison_id) JOIN product p USING(product_id)
                WHERE c.user_id=? GROUP BY c.comparison_id ORDER BY c.created_at DESC
                """, user);
    }

    List<Integer> openComparison(String code) throws Exception {
        return db.write(connection -> {
            int id = Db.id(connection, """
                    UPDATE comparison SET view_count=view_count+1 WHERE share_url=? RETURNING comparison_id
                    """, code);
            var rows = Db.grid(connection, """
                    SELECT product_id FROM comparison_product WHERE comparison_id=? ORDER BY display_position
                    """, id).rows();
            if (rows.size() < 2) {
                throw new IllegalArgumentException("Some products in this comparison are no longer available.");
            }
            return rows.stream().map(row -> (Integer) row[0]).toList();
        });
    }

    void deleteComparison(int user, int comparison) throws Exception {
        db.change("DELETE FROM comparison WHERE comparison_id=? AND user_id=?", comparison, user);
    }

    Db.Grid builds(Integer viewer) throws Exception {
        return db.grid("""
                SELECT b.build_id AS "ID",b.name AS "Build",u.username AS "Owner",b.purpose AS "Purpose",
                    b.is_public AS "Public",sum(p.quantity) AS "Parts",b.created_at AS "Created",
                    b.member_id AS "Owner ID"
                FROM pc_build b JOIN app_user u ON u.user_id=b.member_id
                LEFT JOIN build_product p USING(build_id)
                WHERE b.is_public OR b.member_id=? GROUP BY b.build_id,u.username ORDER BY b.created_at DESC
                """, viewer);
    }

    void createBuild(int member, String name, String purpose, boolean isPublic, List<Part> parts) throws Exception {
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("Select at least one part.");
        }
        db.write(connection -> {
            Db.id(connection, "SELECT user_id FROM member WHERE user_id=? FOR UPDATE", member);
            int room = Db.id(connection, """
                    SELECT CASE WHEN p.max_saved_builds IS NULL OR
                        p.max_saved_builds>(SELECT count(*) FROM pc_build WHERE member_id=m.user_id)
                        THEN 1 ELSE 0 END FROM member m JOIN membership_plan p USING(plan_id) WHERE m.user_id=?
                    """, member);
            if (room == 0) {
                throw new IllegalArgumentException("Your membership plan has reached its saved-build limit.");
            }
            int id = Db.id(connection, """
                    INSERT INTO pc_build(build_id,member_id,name,purpose,is_public)
                    VALUES(nextval('desktop_id_seq'),?,?,?,?) RETURNING build_id
                    """, member, name, purpose, isPublic);
            insertParts(connection, id, parts);
            return null;
        });
    }

    void editBuild(int member, int id, String name, String purpose, boolean isPublic, List<Part> parts)
            throws Exception {
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("Select at least one part.");
        }
        db.write(connection -> {
            Db.changed(Db.update(connection, """
                    UPDATE pc_build SET name=?,purpose=?,is_public=? WHERE build_id=? AND member_id=?
                    """, name, purpose, isPublic, id, member), "You can edit only your own builds.");
            Db.update(connection, "DELETE FROM build_product WHERE build_id=?", id);
            insertParts(connection, id, parts);
            return null;
        });
    }

    private static void insertParts(Connection connection, int id, List<Part> parts) throws SQLException {
        for (Part part : parts) {
            Db.update(connection, "INSERT INTO build_product VALUES(?,?,?)", id, part.productId(), part.quantity());
        }
    }

    void deleteBuild(int member, int id) throws Exception {
        db.change("DELETE FROM pc_build WHERE build_id=? AND member_id=?", id, member);
    }

    Db.Grid buildParts(int id, Integer viewer) throws Exception {
        return db.grid("""
                SELECT p.product_id AS "ID",p.model_name AS "Product",p.kind AS "Type",bp.quantity AS "Quantity",
                    round(o.usd,2) AS "Unit USD",round(bp.quantity*o.usd,2) AS "Subtotal USD"
                FROM build_product bp JOIN pc_build b USING(build_id) JOIN catalog_product p USING(product_id)
                LEFT JOIN LATERAL (
                    SELECT min(o.price*c.rate_to_usd) AS usd FROM offer o
                    JOIN retailer r USING(retailer_id) JOIN currency c USING(currency_code)
                    WHERE o.product_id=p.product_id AND o.in_stock
                ) o ON true
                WHERE b.build_id=? AND (b.is_public OR b.member_id=?) ORDER BY p.kind,p.model_name
                """, id, viewer);
    }

    Db.Grid compatibility(int id, Integer viewer) throws Exception {
        return db.grid("""
                WITH parts AS (
                    SELECT bp.product_id,bp.quantity,p.model_name FROM build_product bp
                    JOIN pc_build b USING(build_id) JOIN product p USING(product_id)
                    WHERE b.build_id=? AND (b.is_public OR b.member_id=?)
                ), problems AS (
                    SELECT 'CPU socket' AS check_name,cpu_part.model_name || ' / ' || board.model_name AS detail
                    FROM parts cpu_part JOIN cpu c USING(product_id) CROSS JOIN parts board
                    JOIN motherboard m ON board.product_id=m.product_id WHERE c.socket_id<>m.socket_id
                    UNION ALL
                    SELECT 'Memory standard or speed',ram_part.model_name || ' / ' || board.model_name
                    FROM parts ram_part JOIN ram r USING(product_id) CROSS JOIN parts board
                    JOIN motherboard m ON board.product_id=m.product_id
                    WHERE NOT EXISTS (SELECT 1 FROM motherboard_memory_standard s WHERE s.product_id=m.product_id
                        AND s.standard_id=r.standard_id AND (r.speed_mts IS NULL OR r.speed_mts<=s.max_speed_mts))
                    UNION ALL
                    SELECT 'Memory kit totals',board.model_name
                    FROM parts board JOIN motherboard m USING(product_id)
                    CROSS JOIN LATERAL (
                        SELECT sum(r.module_count*p.quantity) slots,sum(r.capacity_gb*p.quantity) gb
                        FROM parts p JOIN ram r USING(product_id)
                    ) needed WHERE needed.slots>m.memory_slots OR needed.gb>m.max_memory_gb
                    UNION ALL
                    SELECT 'Board form factor',board.model_name || ' / ' || chassis.model_name
                    FROM parts board JOIN motherboard m USING(product_id) CROSS JOIN parts chassis
                    JOIN pc_case pc ON pc.product_id=chassis.product_id
                    WHERE NOT EXISTS (SELECT 1 FROM case_form_factor f
                        WHERE f.product_id=pc.product_id AND f.form_factor_id=m.form_factor_id)
                    UNION ALL
                    SELECT 'Cooler socket or TDP',fan.model_name || ' / ' || chip.model_name
                    FROM parts fan JOIN cpu_cooler f USING(product_id) CROSS JOIN parts chip
                    JOIN cpu c ON c.product_id=chip.product_id
                    WHERE c.tdp_watts>f.max_tdp_watts OR NOT EXISTS (SELECT 1 FROM cooler_socket s
                        WHERE s.product_id=f.product_id AND s.socket_id=c.socket_id)
                    UNION ALL
                    SELECT 'Board interface',card.model_name || ' / ' || board.model_name
                    FROM parts card JOIN (
                        SELECT product_id,interface_id FROM gpu UNION ALL SELECT product_id,interface_id FROM storage
                    ) d USING(product_id) CROSS JOIN parts board JOIN motherboard m ON m.product_id=board.product_id
                    WHERE NOT EXISTS (SELECT 1 FROM motherboard_interface i
                        WHERE i.product_id=m.product_id AND i.interface_id=d.interface_id AND i.slot_count>=card.quantity)
                    UNION ALL
                    SELECT 'GPU power connectors',supply.model_name || ' / ' || pc.name
                    FROM parts supply JOIN power_supply ps USING(product_id)
                    CROSS JOIN (SELECT connector_id,sum(g.connector_count*p.quantity) AS qty
                        FROM parts p JOIN gpu_connector g USING(product_id) GROUP BY connector_id) required
                    JOIN power_connector pc USING(connector_id)
                    LEFT JOIN power_supply_connector available
                      ON available.product_id=ps.product_id AND available.connector_id=required.connector_id
                    WHERE COALESCE(available.connector_count,0)<required.qty
                )
                SELECT check_name AS "Check",detail AS "Parts to verify" FROM problems ORDER BY 1,2
                """, id, viewer);
    }
}
