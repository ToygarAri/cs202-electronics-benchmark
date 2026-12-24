-- Apply once after benchmark.sql. This migration does not replace any original tables.
BEGIN;

CREATE SEQUENCE desktop_id_seq AS integer START WITH 1000000;

ALTER TABLE review ADD COLUMN hidden_at timestamp;
ALTER TABLE review ADD COLUMN hidden_by integer REFERENCES moderator(user_id) ON DELETE SET NULL;

-- Use the source subtype rows to determine the category instead of duplicating it.
CREATE VIEW catalog_product AS
SELECT p.product_id, p.model_name, b.name AS brand, m.name AS manufacturer,
       COALESCE(t.kind, 'Unclassified') AS kind, p.release_date, p.launch_price,
       p.status, r.average_rating, r.review_count
FROM product p
JOIN brand b USING (brand_id)
JOIN manufacturer m USING (manufacturer_id)
LEFT JOIN (
    SELECT product_id, 'CPU' AS kind FROM cpu
    UNION ALL SELECT product_id, 'GPU' FROM gpu
    UNION ALL SELECT product_id, 'RAM' FROM ram
    UNION ALL SELECT s.product_id, CASE WHEN x.product_id IS NOT NULL THEN 'SSD'
        WHEN h.product_id IS NOT NULL THEN 'HDD' ELSE 'Storage' END
    FROM storage s LEFT JOIN ssd x USING (product_id) LEFT JOIN hdd h USING (product_id)
    UNION ALL SELECT product_id, 'Motherboard' FROM motherboard
    UNION ALL SELECT product_id, 'Power supply' FROM power_supply
    UNION ALL SELECT product_id, 'CPU cooler' FROM cpu_cooler
    UNION ALL SELECT product_id, 'Case' FROM pc_case
    UNION ALL SELECT product_id, 'Peripheral' FROM peripheral
) t USING (product_id)
LEFT JOIN (
    SELECT product_id, round(avg(rating), 2) AS average_rating, count(*) AS review_count
    FROM review WHERE hidden_at IS NULL GROUP BY product_id
) r USING (product_id);

-- Each test/OS cohort has a common unit and direction. The best tied score
-- receives the highest percentile; a single observation has no percentile.
CREATE VIEW benchmark_result AS
SELECT s.product_id, s.test_id, s.os_id, s.version, s.score_value,
       rank() OVER cohort AS place,
       CASE WHEN count(*) OVER (PARTITION BY s.test_id, s.os_id, s.version) > 1
       THEN round(((1 - percent_rank() OVER cohort) * 100)::numeric, 2) END AS percentile
FROM scores s JOIN benchmark_test t USING (test_id)
WINDOW cohort AS (
    PARTITION BY s.test_id, s.os_id, s.version
    ORDER BY CASE WHEN t.higher_is_better THEN -s.score_value ELSE s.score_value END
);

CREATE INDEX scores_test_os_idx ON scores(test_id, os_id, version);
CREATE INDEX offer_product_idx ON offer(product_id);
CREATE INDEX price_history_offer_date_idx ON price_history(retailer_id, product_id, recorded_date DESC);
CREATE INDEX review_product_idx ON review(product_id);
CREATE INDEX notification_user_idx ON notification(user_id, sent_at DESC);

-- Provide choices on an empty catalog while preserving any existing imported plans.
INSERT INTO membership_plan (plan_id, name, monthly_price, ad_free, max_saved_builds)
VALUES (-1, 'Free', 0, false, 5), (-2, 'Plus', 4.99, true, NULL)
ON CONFLICT DO NOTHING;

INSERT INTO badge (badge_id,name,description,criteria)
VALUES (-1,'First review','You shared your first hardware review.','Write one product review.')
ON CONFLICT DO NOTHING;

CREATE FUNCTION award_review_badge() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO member_badge (member_id,badge_id) VALUES (NEW.member_id,-1)
    ON CONFLICT DO NOTHING;
    RETURN NEW;
END;
$$;

CREATE TRIGGER review_badge AFTER INSERT ON review
FOR EACH ROW EXECUTE FUNCTION award_review_badge();

CREATE FUNCTION alert_offer_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.in_stock THEN
        INSERT INTO notification (notification_id,user_id,message,type)
        SELECT nextval('desktop_id_seq'),a.member_id,
               p.model_name || ' at ' || r.name || ' reached ' || NEW.price || ' ' || trim(r.currency_code),
               'Price alert'
        FROM price_alert a JOIN product p USING(product_id) JOIN retailer r USING(retailer_id)
        WHERE (a.product_id,a.retailer_id)=(NEW.product_id,NEW.retailer_id)
          AND a.is_active AND NEW.price<=a.target_price
          AND (NOT OLD.in_stock OR OLD.price>a.target_price);
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER offer_alert AFTER UPDATE OF price,in_stock ON offer
FOR EACH ROW EXECUTE FUNCTION alert_offer_change();

CREATE FUNCTION alert_saved_target() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT NEW.is_active THEN
        RETURN NEW;
    END IF;
    IF TG_OP='UPDATE' AND OLD.is_active AND OLD.target_price=NEW.target_price THEN
        RETURN NEW;
    END IF;
    INSERT INTO notification (notification_id,user_id,message,type)
    SELECT nextval('desktop_id_seq'),NEW.member_id,
           p.model_name || ' at ' || r.name || ' is already at ' || o.price || ' ' || trim(r.currency_code),
           'Price alert'
    FROM offer o JOIN product p USING(product_id) JOIN retailer r USING(retailer_id)
    WHERE (o.product_id,o.retailer_id)=(NEW.product_id,NEW.retailer_id)
      AND o.in_stock AND o.price<=NEW.target_price;
    RETURN NEW;
END;
$$;

CREATE TRIGGER saved_target_alert AFTER INSERT OR UPDATE OF target_price,is_active ON price_alert
FOR EACH ROW EXECUTE FUNCTION alert_saved_target();

COMMIT;
