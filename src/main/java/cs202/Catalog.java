package cs202;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Catalog {
    record Product(int id, String kind, String name, Map<String, Db.Grid> sections) {}
    record Release(int osId, String version, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    static final String[] KINDS = {
        "All types", "CPU", "GPU", "RAM", "SSD", "HDD", "Storage", "Motherboard", "Power supply",
        "CPU cooler", "Case", "Peripheral", "Unclassified"
    };

    private final Db db;

    Catalog(Db db) {
        this.db = db;
    }

    Db.Grid search(String search, String kind) throws Exception {
        return db.grid("""
                SELECT product_id AS "ID", model_name AS "Model", kind AS "Type", brand AS "Brand",
                    manufacturer AS "Manufacturer", release_date AS "Released",
                    launch_price AS "Launch USD", status AS "Status", average_rating AS "Rating / 5",
                    COALESCE(review_count,0) AS "Reviews"
                FROM catalog_product
                WHERE (?='All types' OR kind=?) AND
                    strpos(lower(concat_ws(' ',model_name,brand,manufacturer)),lower(?))>0
                ORDER BY model_name,product_id
                """, kind, kind, search);
    }

    List<Db.Choice> products() throws Exception {
        return db.choices("""
                SELECT product_id, model_name || ' (' || kind || ')'
                FROM catalog_product ORDER BY model_name,product_id
                """);
    }

    Product product(int id) throws Exception {
        return db.read(connection -> {
            Db.Grid overview = Db.grid(connection, """
                    SELECT model_name AS "Model", kind AS "Type", brand AS "Brand",
                        manufacturer AS "Manufacturer", release_date AS "Released", status AS "Status",
                        launch_price AS "Launch USD", average_rating AS "Rating / 5"
                    FROM catalog_product WHERE product_id=?
                    """, id);
            if (overview.empty()) {
                throw new IllegalArgumentException("This product is no longer available.");
            }
            String kind = (String) overview.rows().get(0)[1];
            Map<String, Db.Grid> sections = new LinkedHashMap<>();
            sections.put("Overview", overview);
            sections.put("Specifications", Db.grid(connection, specs(kind), id));
            addCompatibility(connection, sections, kind, id);
            sections.put("Scores", Db.grid(connection, """
                    SELECT c.name AS "Category", t.name AS "Test", os.name AS "OS", s.version AS "Release",
                        s.score_value AS "Score", t.unit AS "Unit", s.place AS "Rank", s.percentile AS "Percentile",
                        s.test_id, s.os_id
                    FROM benchmark_result s JOIN benchmark_test t USING(test_id)
                    JOIN test_category c USING(category_id) JOIN operating_system os USING(os_id)
                    WHERE s.product_id=? ORDER BY c.name,t.name,os.name,s.version
                    """, id));
            sections.put("Images", Db.grid(connection, """
                    SELECT caption AS "Caption", is_main AS "Main", image_url AS "Image URL"
                    FROM product_image WHERE product_id=? ORDER BY is_main DESC,image_no
                    """, id));
            sections.put("Firmware", Db.grid(connection, """
                    SELECT version_no AS "Version",release_date AS "Released",is_beta AS "Beta",
                       changelog AS "Changes" FROM firmware_version
                    WHERE product_id=? ORDER BY release_date DESC,version_no
                    """, id));
            sections.put("Known issues", Db.grid(connection, """
                    SELECT i.title AS "Issue", i.severity AS "Severity", i.status AS "Status",
                        i.reported_date AS "Reported", i.description AS "Description",
                        string_agg(p.model_name || ' ' || f.version_no, ', ' ORDER BY p.model_name,f.version_no)
                            AS "Fixed by"
                    FROM known_issue i LEFT JOIN firmware_fix f ON (i.product_id,i.issue_no)=(f.issue_product_id,f.issue_no)
                    LEFT JOIN product p ON p.product_id=f.firmware_product_id WHERE i.product_id=?
                    GROUP BY i.product_id,i.issue_no ORDER BY i.issue_no
                    """, id));
            sections.put("Discussions", Db.grid(connection, """
                    SELECT f.thread_id AS "ID",f.title AS "Thread",c.name AS "Forum"
                    FROM thread_product t JOIN forum_thread f USING(thread_id)
                    JOIN forum_category c USING(forum_id) WHERE t.product_id=? ORDER BY f.created_at DESC
                    """, id));
            sections.put("News", Db.grid(connection, """
                    SELECT n.article_id AS "ID",n.title AS "Article",n.publish_date AS "Published"
                    FROM article_product a JOIN news_article n USING(article_id)
                    WHERE a.product_id=? ORDER BY n.publish_date DESC,n.article_id DESC
                    """, id));
            return new Product(id, kind, (String) overview.rows().get(0)[0], sections);
        });
    }

    private static String specs(String kind) {
        return switch (kind) {
            case "CPU" -> """
                    SELECT s.name AS "Socket", a.name AS "Architecture",a.process_node_nm AS "Process nm",
                        a.instruction_set AS "Instruction set",c.cores,c.threads,
                        c.base_clock_ghz,c.boost_clock_ghz,c.l3_cache_mb,c.tdp_watts,c.integrated_graphics
                    FROM cpu c JOIN socket s USING(socket_id) JOIN architecture a USING(arch_id) WHERE product_id=?
                    """;
            case "GPU" -> """
                    SELECT a.name AS "Architecture",a.process_node_nm AS "Process nm",i.name AS "Interface",
                        g.vram_gb,g.memory_type,g.core_clock_mhz,g.boost_clock_mhz,g.memory_bus_bits,g.tdp_watts
                    FROM gpu g JOIN architecture a USING(arch_id) JOIN hardware_interface i USING(interface_id)
                    WHERE product_id=?
                    """;
            case "RAM" -> """
                    SELECT s.name AS "Standard",s.voltage AS "Standard voltage",r.capacity_gb,
                        r.speed_mts,r.cas_latency,r.module_count,r.has_rgb
                    FROM ram r JOIN memory_standard s USING(standard_id) WHERE product_id=?
                    """;
            case "SSD", "HDD", "Storage" -> """
                    SELECT i.name AS "Interface",s.capacity_gb,s.drive_form_factor,
                        x.seq_read_mbs,x.seq_write_mbs,x.nand_type,x.has_dram_cache,h.rpm,h.cache_mb,h.recording_type
                    FROM storage s JOIN hardware_interface i USING(interface_id)
                    LEFT JOIN ssd x USING(product_id) LEFT JOIN hdd h USING(product_id) WHERE product_id=?
                    """;
            case "Motherboard" -> """
                    SELECT s.name AS "Socket",c.name AS "Chipset",c.pcie_version,c.overclocking_support,
                        f.name AS "Form factor",m.memory_slots,m.max_memory_gb,m.m2_slots,m.wifi_included
                    FROM motherboard m JOIN socket s ON s.socket_id=m.socket_id
                    JOIN chipset c USING(chipset_id) JOIN form_factor f USING(form_factor_id) WHERE product_id=?
                    """;
            case "Power supply" -> "SELECT wattage,efficiency_rating,modularity,fan_size_mm FROM power_supply WHERE product_id=?";
            case "CPU cooler" -> "SELECT cooler_type,fan_size_mm,max_tdp_watts,noise_db FROM cpu_cooler WHERE product_id=?";
            case "Case" -> "SELECT max_gpu_length_mm,max_cooler_height_mm,drive_bays,side_panel FROM pc_case WHERE product_id=?";
            case "Peripheral" -> "SELECT peripheral_type,is_wireless,connection_type,has_rgb FROM peripheral WHERE product_id=?";
            default -> "SELECT kind AS \"Type\" FROM catalog_product WHERE product_id=?";
        };
    }

    private static void addCompatibility(Connection c, Map<String, Db.Grid> sections, String kind, int id)
            throws SQLException {
        switch (kind) {
            case "Motherboard" -> {
                sections.put("Memory standards", Db.grid(c, """
                        SELECT s.name AS "Standard", m.max_speed_mts AS "Maximum MT/s"
                        FROM motherboard_memory_standard m JOIN memory_standard s USING(standard_id)
                        WHERE product_id=? ORDER BY s.name
                        """, id));
                sections.put("Interfaces", Db.grid(c, """
                        SELECT i.name AS "Interface", m.slot_count AS "Slots",i.max_bandwidth_gbs AS "GB/s"
                        FROM motherboard_interface m JOIN hardware_interface i USING(interface_id)
                        WHERE product_id=? ORDER BY i.name
                        """, id));
            }
            case "GPU", "Power supply" -> {
                String relation = kind.equals("GPU") ? "gpu_connector" : "power_supply_connector";
                sections.put("Connectors", Db.grid(c, """
                        SELECT p.name AS "Connector",r.connector_count AS "Count",p.pin_count AS "Pins",
                            p.max_watts AS "Maximum watts"
                        FROM %s r JOIN power_connector p USING(connector_id) WHERE product_id=? ORDER BY p.name
                        """.formatted(relation), id));
            }
            case "CPU cooler" -> sections.put("Sockets", Db.grid(c, """
                    SELECT s.name AS "Socket",m.mounting_kit_included AS "Mounting kit included"
                    FROM cooler_socket m JOIN socket s USING(socket_id) WHERE product_id=? ORDER BY s.name
                    """, id));
            case "Case" -> sections.put("Form factors", Db.grid(c, """
                    SELECT f.name AS "Form factor", f.width_mm AS "Width mm", f.depth_mm AS "Depth mm"
                    FROM case_form_factor m JOIN form_factor f USING(form_factor_id)
                    WHERE product_id=? ORDER BY f.name
                    """, id));
            default -> { }
        }
    }

    List<Db.Choice> categories() throws Exception {
        return db.choices("SELECT category_id,name FROM test_category ORDER BY name");
    }

    List<Release> releases() throws Exception {
        return db.grid("""
                SELECT os_id,version,o.name || ' ' || r.version
                FROM os_release r JOIN operating_system o USING(os_id)
                ORDER BY o.name,r.release_date DESC NULLS LAST,r.version
                """).rows().stream().map(row -> new Release((int) row[0], (String) row[1], (String) row[2])).toList();
    }

    Db.Grid rankings(int category, Release release, String kind) throws Exception {
        int index = release == null ? 0 : 1;
        return db.grid("""
                WITH filtered AS (
                    SELECT r.*,t.weight FROM benchmark_result r JOIN benchmark_test t USING(test_id)
                    JOIN catalog_product p USING(product_id)
                    WHERE (?=0 OR t.category_id=?) AND (?=0 OR (r.os_id=? AND r.version=?))
                      AND (?='All types' OR p.kind=?)
                ), tests AS (
                    SELECT product_id,test_id,weight,avg(percentile) AS percentile
                    FROM filtered GROUP BY product_id,test_id,weight
                ), totals AS (
                    SELECT product_id,count(percentile) AS tests,
                        round(sum(percentile*weight)/NULLIF(sum(weight) FILTER (WHERE percentile IS NOT NULL),0),2)
                            AS composite
                    FROM tests GROUP BY product_id
                )
                SELECT p.product_id AS "ID",p.model_name AS "Model",p.kind AS "Type",
                    t.composite AS "Weighted percentile",t.tests AS "Ranked tests"
                FROM totals t JOIN catalog_product p USING(product_id)
                ORDER BY t.composite DESC NULLS LAST,t.tests DESC,p.model_name
                """, category, category, index, release == null ? 0 : release.osId(),
                release == null ? "" : release.version(), kind, kind);
    }

    Db.Grid compare(List<Product> products) throws Exception {
        List<String> columns = new ArrayList<>(List.of("Specification"));
        Map<String, Object[]> lines = new LinkedHashMap<>();
        for (int i = 0; i < products.size(); i++) {
            Product product = products.get(i);
            columns.add(product.name());
            for (String section : List.of("Overview", "Specifications")) {
                Db.Grid grid = product.sections().get(section);
                if (!grid.empty()) {
                    for (int column = 0; column < grid.columns().size(); column++) {
                        String name = Ui.humanize(grid.columns().get(column));
                        Object value = grid.rows().get(0)[column];
                        if (value == null || name.equals("Model")) {
                            continue;
                        }
                        Object[] line = lines.computeIfAbsent(name, field -> {
                            Object[] cells = new Object[products.size() + 1];
                            cells[0] = field;
                            return cells;
                        });
                        line[i + 1] = value;
                    }
                }
            }
        }
        return new Db.Grid(columns, new ArrayList<>(lines.values()));
    }

    Db.Grid compareScores(List<Product> products) {
        record Test(int testId, int osId, String version) {}
        List<String> columns = new ArrayList<>(List.of("Category", "Test", "OS", "Release", "Unit"));
        Map<Test, Object[]> lines = new LinkedHashMap<>();
        for (int i = 0; i < products.size(); i++) {
            Product product = products.get(i);
            columns.add(product.name());
            for (Object[] score : product.sections().get("Scores").rows()) {
                Test key = new Test((int) score[8], (int) score[9], (String) score[3]);
                Object[] line = lines.computeIfAbsent(key, test -> {
                    Object[] cells = new Object[products.size() + 5];
                    System.arraycopy(score, 0, cells, 0, 4);
                    cells[4] = score[5];
                    return cells;
                });
                line[i + 5] = score[4];
            }
        }
        return new Db.Grid(columns, new ArrayList<>(lines.values()));
    }
}
