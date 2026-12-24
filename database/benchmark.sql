-- CS202: Electronics Benchmarking and Comparison Database

BEGIN;

-- Currency, location and product catalog

CREATE TABLE currency (
    currency_code char(3) PRIMARY KEY,
    name          text NOT NULL,
    symbol        text NOT NULL,
    rate_to_usd   numeric(20,10) NOT NULL CHECK (rate_to_usd > 0)
);

CREATE TABLE country (
    country_code  char(2) PRIMARY KEY,
    name          text NOT NULL,
    region        text,
    currency_code char(3) NOT NULL REFERENCES currency (currency_code)
);

CREATE TABLE manufacturer (
    manufacturer_id integer PRIMARY KEY,
    name            text NOT NULL,
    website         text,
    founded_year    integer,
    country_code    char(2) NOT NULL REFERENCES country (country_code)
);

CREATE TABLE brand (
    brand_id        integer PRIMARY KEY,
    name            text NOT NULL,
    target_segment  text,
    manufacturer_id integer NOT NULL REFERENCES manufacturer (manufacturer_id)
);

CREATE TABLE product (
    product_id   integer PRIMARY KEY,
    brand_id     integer NOT NULL REFERENCES brand (brand_id),
    model_name   text NOT NULL,
    release_date date,
    launch_price numeric(14,2) CHECK (launch_price >= 0),
    status       text NOT NULL CHECK (status IN ('active', 'discontinued', 'upcoming'))
);

-- Each weak entity uses its owner's key together with its own partial key.
CREATE TABLE product_image (
    product_id integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    image_no   integer NOT NULL CHECK (image_no > 0),
    image_url  text NOT NULL,
    caption    text,
    is_main    boolean NOT NULL DEFAULT false,
    PRIMARY KEY (product_id, image_no)
);

CREATE TABLE firmware_version (
    product_id   integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    version_no   text NOT NULL,
    release_date date NOT NULL,
    changelog    text,
    is_beta      boolean NOT NULL DEFAULT false,
    PRIMARY KEY (product_id, version_no)
);

CREATE TABLE known_issue (
    product_id    integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    issue_no      integer NOT NULL CHECK (issue_no > 0),
    title         text NOT NULL,
    description   text,
    severity      text NOT NULL CHECK (severity IN ('low', 'medium', 'high')),
    reported_date date NOT NULL DEFAULT CURRENT_DATE,
    status        text NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'fixed')),
    PRIMARY KEY (product_id, issue_no)
);

-- A motherboard firmware update can fix an issue reported against a different product.
CREATE TABLE firmware_fix (
    firmware_product_id integer NOT NULL,
    version_no          text NOT NULL,
    issue_product_id    integer NOT NULL,
    issue_no            integer NOT NULL,
    PRIMARY KEY (firmware_product_id, version_no, issue_product_id, issue_no),
    FOREIGN KEY (firmware_product_id, version_no)
        REFERENCES firmware_version (product_id, version_no) ON DELETE CASCADE,
    FOREIGN KEY (issue_product_id, issue_no)
        REFERENCES known_issue (product_id, issue_no) ON DELETE CASCADE
);

-- Hardware standards and compatibility

CREATE TABLE socket (
    socket_id    integer PRIMARY KEY,
    name         text NOT NULL,
    pin_count    integer CHECK (pin_count > 0),
    release_year integer
);

CREATE TABLE chipset (
    chipset_id           integer PRIMARY KEY,
    name                 text NOT NULL,
    pcie_version         text,
    overclocking_support boolean,
    manufacturer_id      integer NOT NULL REFERENCES manufacturer (manufacturer_id),
    socket_id            integer NOT NULL REFERENCES socket (socket_id),
    UNIQUE (chipset_id, socket_id)
);

CREATE TABLE memory_standard (
    standard_id    integer PRIMARY KEY,
    name           text NOT NULL,
    base_speed_mts integer CHECK (base_speed_mts > 0),
    voltage        numeric(5,3) CHECK (voltage > 0)
);

CREATE TABLE architecture (
    arch_id         integer PRIMARY KEY,
    name            text NOT NULL,
    arch_type       text NOT NULL CHECK (arch_type IN ('CPU', 'GPU')),
    process_node_nm numeric(7,3) CHECK (process_node_nm > 0),
    release_year    integer,
    instruction_set text,
    manufacturer_id integer NOT NULL REFERENCES manufacturer (manufacturer_id),
    CHECK (arch_type = 'CPU' OR instruction_set IS NULL)
);

CREATE TABLE hardware_interface (
    interface_id      integer PRIMARY KEY,
    name              text NOT NULL,
    max_bandwidth_gbs numeric(12,3) CHECK (max_bandwidth_gbs > 0)
);

CREATE TABLE form_factor (
    form_factor_id integer PRIMARY KEY,
    name           text NOT NULL,
    width_mm       numeric(8,2) CHECK (width_mm > 0),
    depth_mm       numeric(8,2) CHECK (depth_mm > 0)
);

CREATE TABLE power_connector (
    connector_id integer PRIMARY KEY,
    name         text NOT NULL,
    pin_count    integer CHECK (pin_count > 0),
    max_watts    numeric(9,2) CHECK (max_watts > 0)
);

-- Product and Storage specializations. Each subtype inherits its parent's primary key.

CREATE TABLE cpu (
    product_id          integer PRIMARY KEY,
    socket_id           integer NOT NULL REFERENCES socket (socket_id),
    arch_id             integer NOT NULL,
    cores               integer CHECK (cores > 0),
    threads             integer CHECK (threads > 0),
    base_clock_ghz      numeric(7,3) CHECK (base_clock_ghz > 0),
    boost_clock_ghz     numeric(7,3) CHECK (boost_clock_ghz > 0),
    l3_cache_mb         numeric(9,3) CHECK (l3_cache_mb >= 0),
    tdp_watts           numeric(8,2) CHECK (tdp_watts >= 0),
    integrated_graphics boolean,
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE,
    FOREIGN KEY (arch_id) REFERENCES architecture (arch_id)
);

CREATE TABLE gpu (
    product_id      integer PRIMARY KEY,
    arch_id         integer NOT NULL,
    interface_id    integer NOT NULL REFERENCES hardware_interface (interface_id),
    vram_gb         numeric(8,3) CHECK (vram_gb >= 0),
    memory_type     text,
    core_clock_mhz  integer CHECK (core_clock_mhz > 0),
    boost_clock_mhz integer CHECK (boost_clock_mhz > 0),
    memory_bus_bits integer CHECK (memory_bus_bits > 0),
    tdp_watts       numeric(8,2) CHECK (tdp_watts >= 0),
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE,
    FOREIGN KEY (arch_id) REFERENCES architecture (arch_id)
);

CREATE TABLE ram (
    product_id   integer PRIMARY KEY,
    standard_id  integer NOT NULL REFERENCES memory_standard (standard_id),
    capacity_gb  numeric(10,3) CHECK (capacity_gb > 0),
    speed_mts    integer CHECK (speed_mts > 0),
    cas_latency  numeric(6,2) CHECK (cas_latency > 0),
    module_count integer CHECK (module_count > 0),
    has_rgb      boolean,
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE
);

CREATE TABLE storage (
    product_id        integer PRIMARY KEY,
    interface_id      integer NOT NULL REFERENCES hardware_interface (interface_id),
    capacity_gb       numeric(12,3) CHECK (capacity_gb > 0),
    drive_form_factor text,
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE
);

CREATE TABLE ssd (
    product_id     integer PRIMARY KEY,
    seq_read_mbs   numeric(12,2) CHECK (seq_read_mbs > 0),
    seq_write_mbs  numeric(12,2) CHECK (seq_write_mbs > 0),
    nand_type      text,
    has_dram_cache boolean,
    FOREIGN KEY (product_id) REFERENCES storage (product_id) ON DELETE CASCADE
);

CREATE TABLE hdd (
    product_id     integer PRIMARY KEY,
    rpm            integer CHECK (rpm > 0),
    cache_mb       numeric(9,2) CHECK (cache_mb >= 0),
    recording_type text CHECK (recording_type IN ('CMR', 'SMR')),
    FOREIGN KEY (product_id) REFERENCES storage (product_id) ON DELETE CASCADE
);

CREATE TABLE motherboard (
    product_id     integer PRIMARY KEY,
    socket_id      integer NOT NULL REFERENCES socket (socket_id),
    chipset_id     integer NOT NULL,
    form_factor_id integer NOT NULL REFERENCES form_factor (form_factor_id),
    memory_slots   integer CHECK (memory_slots >= 0),
    max_memory_gb  integer CHECK (max_memory_gb > 0),
    m2_slots       integer CHECK (m2_slots >= 0),
    wifi_included  boolean,
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE,
    FOREIGN KEY (chipset_id, socket_id) REFERENCES chipset (chipset_id, socket_id)
);

CREATE TABLE power_supply (
    product_id        integer PRIMARY KEY,
    wattage           integer CHECK (wattage > 0),
    efficiency_rating text,
    modularity        text,
    fan_size_mm       numeric(7,2) CHECK (fan_size_mm >= 0),
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE
);

CREATE TABLE cpu_cooler (
    product_id    integer PRIMARY KEY,
    cooler_type   text,
    fan_size_mm   numeric(7,2) CHECK (fan_size_mm >= 0),
    max_tdp_watts numeric(8,2) CHECK (max_tdp_watts > 0),
    noise_db      numeric(6,2) CHECK (noise_db >= 0),
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE
);

CREATE TABLE pc_case (
    product_id           integer PRIMARY KEY,
    max_gpu_length_mm    numeric(8,2) CHECK (max_gpu_length_mm > 0),
    max_cooler_height_mm numeric(8,2) CHECK (max_cooler_height_mm > 0),
    drive_bays           integer CHECK (drive_bays >= 0),
    side_panel           text,
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE
);

CREATE TABLE peripheral (
    product_id      integer PRIMARY KEY,
    peripheral_type text NOT NULL CHECK (peripheral_type IN ('mouse', 'keyboard', 'headset')),
    is_wireless     boolean,
    connection_type text,
    has_rgb         boolean,
    FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE
);

CREATE TABLE cooler_socket (
    product_id            integer NOT NULL REFERENCES cpu_cooler (product_id) ON DELETE CASCADE,
    socket_id             integer NOT NULL REFERENCES socket (socket_id),
    mounting_kit_included boolean NOT NULL,
    PRIMARY KEY (product_id, socket_id)
);

CREATE TABLE motherboard_memory_standard (
    product_id    integer NOT NULL REFERENCES motherboard (product_id) ON DELETE CASCADE,
    standard_id   integer NOT NULL REFERENCES memory_standard (standard_id),
    max_speed_mts integer NOT NULL CHECK (max_speed_mts > 0),
    PRIMARY KEY (product_id, standard_id)
);

CREATE TABLE motherboard_interface (
    product_id   integer NOT NULL REFERENCES motherboard (product_id) ON DELETE CASCADE,
    interface_id integer NOT NULL REFERENCES hardware_interface (interface_id),
    slot_count   integer NOT NULL CHECK (slot_count > 0),
    PRIMARY KEY (product_id, interface_id)
);

CREATE TABLE case_form_factor (
    product_id     integer NOT NULL REFERENCES pc_case (product_id) ON DELETE CASCADE,
    form_factor_id integer NOT NULL REFERENCES form_factor (form_factor_id),
    PRIMARY KEY (product_id, form_factor_id)
);

CREATE TABLE power_supply_connector (
    product_id      integer NOT NULL REFERENCES power_supply (product_id) ON DELETE CASCADE,
    connector_id    integer NOT NULL REFERENCES power_connector (connector_id),
    connector_count integer NOT NULL CHECK (connector_count > 0),
    PRIMARY KEY (product_id, connector_id)
);

CREATE TABLE gpu_connector (
    product_id      integer NOT NULL REFERENCES gpu (product_id) ON DELETE CASCADE,
    connector_id    integer NOT NULL REFERENCES power_connector (connector_id),
    connector_count integer NOT NULL CHECK (connector_count > 0),
    PRIMARY KEY (product_id, connector_id)
);

-- Accounts and roles. A user can be a member, moderator and administrator at the same time.

CREATE TABLE app_user (
    user_id       integer PRIMARY KEY,
    username      text NOT NULL UNIQUE,
    email         text NOT NULL UNIQUE,
    password_hash text NOT NULL,
    join_date     date NOT NULL DEFAULT CURRENT_DATE,
    last_login    timestamp,
    country_code  char(2) REFERENCES country (country_code)
);

CREATE TABLE membership_plan (
    plan_id          integer PRIMARY KEY,
    name             text NOT NULL UNIQUE,
    monthly_price    numeric(12,2) NOT NULL CHECK (monthly_price >= 0),
    ad_free          boolean NOT NULL,
    max_saved_builds integer CHECK (max_saved_builds >= 0)
);

CREATE TABLE member (
    user_id           integer PRIMARY KEY REFERENCES app_user (user_id) ON DELETE CASCADE,
    reputation_points integer NOT NULL DEFAULT 0,
    is_verified       boolean NOT NULL DEFAULT false,
    plan_id           integer NOT NULL REFERENCES membership_plan (plan_id),
    start_date        date NOT NULL DEFAULT CURRENT_DATE,
    renewal_date      date,
    CHECK (renewal_date >= start_date)
);

CREATE TABLE moderator (
    user_id         integer PRIMARY KEY REFERENCES app_user (user_id) ON DELETE CASCADE,
    moderator_since date NOT NULL DEFAULT CURRENT_DATE,
    actions_count   integer NOT NULL DEFAULT 0 CHECK (actions_count >= 0)
);

CREATE TABLE administrator (
    user_id     integer PRIMARY KEY REFERENCES app_user (user_id) ON DELETE CASCADE,
    admin_level integer NOT NULL,
    department  text
);

CREATE TABLE badge (
    badge_id    integer PRIMARY KEY,
    name        text NOT NULL,
    description text,
    criteria    text
);

CREATE TABLE member_badge (
    member_id   integer NOT NULL REFERENCES member (user_id) ON DELETE CASCADE,
    badge_id    integer NOT NULL REFERENCES badge (badge_id) ON DELETE CASCADE,
    earned_date date NOT NULL DEFAULT CURRENT_DATE,
    PRIMARY KEY (member_id, badge_id)
);

CREATE TABLE notification (
    notification_id integer PRIMARY KEY,
    user_id         integer NOT NULL REFERENCES app_user (user_id) ON DELETE CASCADE,
    message         text NOT NULL,
    type            text NOT NULL,
    sent_at         timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_read         boolean NOT NULL DEFAULT false
);

-- Benchmark tests, operating system releases and the ternary scores relationship

CREATE TABLE test_category (
    category_id    integer PRIMARY KEY,
    name           text NOT NULL,
    weight_formula text
);

CREATE TABLE benchmark_test (
    test_id          integer PRIMARY KEY,
    category_id      integer NOT NULL REFERENCES test_category (category_id),
    name             text NOT NULL,
    unit             text NOT NULL,
    higher_is_better boolean NOT NULL,
    description      text,
    weight           numeric(12,6) NOT NULL CHECK (weight >= 0)
);

CREATE TABLE operating_system (
    os_id     integer PRIMARY KEY,
    name      text NOT NULL,
    developer text,
    family    text
);

CREATE TABLE os_release (
    os_id        integer NOT NULL REFERENCES operating_system (os_id) ON DELETE CASCADE,
    version      text NOT NULL,
    build_number text,
    release_date date,
    is_lts       boolean NOT NULL DEFAULT false,
    PRIMARY KEY (os_id, version)
);

-- The OS release contributes both os_id and version to the score's key.
CREATE TABLE scores (
    product_id  integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    test_id     integer NOT NULL REFERENCES benchmark_test (test_id) ON DELETE CASCADE,
    os_id       integer NOT NULL,
    version     text NOT NULL,
    score_value numeric NOT NULL,
    PRIMARY KEY (product_id, test_id, os_id, version),
    FOREIGN KEY (os_id, version) REFERENCES os_release (os_id, version) ON DELETE CASCADE
);

-- Retailers, offers and prices. An offer is one (retailer, product) pair.

CREATE TABLE retailer (
    retailer_id   integer PRIMARY KEY,
    name          text NOT NULL,
    website       text,
    trust_score   numeric CHECK (trust_score BETWEEN 0 AND 100),
    currency_code char(3) NOT NULL REFERENCES currency (currency_code)
);

CREATE TABLE retailer_country (
    retailer_id                integer NOT NULL REFERENCES retailer (retailer_id) ON DELETE CASCADE,
    country_code               char(2) NOT NULL REFERENCES country (country_code),
    ships_from_local_warehouse boolean NOT NULL,
    PRIMARY KEY (retailer_id, country_code)
);

CREATE TABLE offer (
    retailer_id  integer NOT NULL REFERENCES retailer (retailer_id) ON DELETE CASCADE,
    product_id   integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    price        numeric(14,2) NOT NULL CHECK (price >= 0),
    product_url  text NOT NULL,
    in_stock     boolean NOT NULL,
    last_checked timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (retailer_id, product_id)
);

CREATE TABLE price_alert (
    member_id    integer NOT NULL REFERENCES member (user_id) ON DELETE CASCADE,
    retailer_id  integer NOT NULL,
    product_id   integer NOT NULL,
    target_price numeric(14,2) NOT NULL CHECK (target_price >= 0),
    created_at   timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_active    boolean NOT NULL DEFAULT true,
    PRIMARY KEY (member_id, retailer_id, product_id),
    FOREIGN KEY (retailer_id, product_id) REFERENCES offer (retailer_id, product_id) ON DELETE CASCADE
);

CREATE TABLE deal (
    deal_id      integer PRIMARY KEY,
    retailer_id  integer NOT NULL,
    product_id   integer NOT NULL,
    title        text NOT NULL,
    discount_pct numeric(5,2) NOT NULL CHECK (discount_pct > 0 AND discount_pct <= 100),
    start_date   date NOT NULL,
    end_date     date NOT NULL,
    coupon_code  text,
    FOREIGN KEY (retailer_id, product_id) REFERENCES offer (retailer_id, product_id) ON DELETE CASCADE,
    CHECK (end_date >= start_date)
);

CREATE TABLE price_history (
    price_record_id integer PRIMARY KEY,
    retailer_id     integer NOT NULL,
    product_id      integer NOT NULL,
    price           numeric(14,2) NOT NULL CHECK (price >= 0),
    recorded_date   timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    in_stock        boolean NOT NULL,
    FOREIGN KEY (retailer_id, product_id) REFERENCES offer (retailer_id, product_id) ON DELETE CASCADE
);

-- Reviews, moderation and the forum

CREATE TABLE review (
    review_id   integer PRIMARY KEY,
    member_id   integer NOT NULL REFERENCES member (user_id),
    product_id  integer NOT NULL REFERENCES product (product_id),
    title       text NOT NULL,
    body        text NOT NULL,
    rating      integer NOT NULL CHECK (rating BETWEEN 1 AND 5),
    posted_date date NOT NULL DEFAULT CURRENT_DATE
);

CREATE TABLE review_vote (
    member_id  integer NOT NULL REFERENCES member (user_id) ON DELETE CASCADE,
    review_id  integer NOT NULL REFERENCES review (review_id) ON DELETE CASCADE,
    is_helpful boolean NOT NULL,
    voted_at   timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (member_id, review_id)
);

CREATE TABLE review_comment (
    review_id  integer NOT NULL REFERENCES review (review_id) ON DELETE CASCADE,
    comment_no integer NOT NULL CHECK (comment_no > 0),
    member_id  integer NOT NULL REFERENCES member (user_id),
    body       text NOT NULL,
    posted_at  timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (review_id, comment_no)
);

CREATE TABLE content_report (
    report_id       integer PRIMARY KEY,
    member_id       integer NOT NULL REFERENCES member (user_id),
    review_id       integer NOT NULL REFERENCES review (review_id) ON DELETE CASCADE,
    moderator_id    integer REFERENCES moderator (user_id),
    reason          text NOT NULL,
    created_at      timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status          text NOT NULL,
    resolution_note text,
    handled_at      timestamp,
    CHECK (handled_at IS NULL OR moderator_id IS NOT NULL)
);

CREATE TABLE forum_category (
    forum_id      integer PRIMARY KEY,
    name          text NOT NULL,
    description   text,
    display_order integer NOT NULL
);

CREATE TABLE forum_moderator (
    forum_id      integer NOT NULL REFERENCES forum_category (forum_id) ON DELETE CASCADE,
    moderator_id  integer NOT NULL REFERENCES moderator (user_id) ON DELETE CASCADE,
    assigned_date date NOT NULL DEFAULT CURRENT_DATE,
    PRIMARY KEY (forum_id, moderator_id)
);

CREATE TABLE forum_thread (
    thread_id       integer PRIMARY KEY,
    forum_id        integer NOT NULL REFERENCES forum_category (forum_id),
    member_id       integer NOT NULL REFERENCES member (user_id),
    title           text NOT NULL,
    created_at      timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_locked       boolean NOT NULL DEFAULT false,
    view_count      integer NOT NULL DEFAULT 0 CHECK (view_count >= 0)
);

CREATE TABLE forum_post (
    thread_id integer NOT NULL REFERENCES forum_thread (thread_id) ON DELETE CASCADE,
    post_no   integer NOT NULL CHECK (post_no > 0),
    member_id integer NOT NULL REFERENCES member (user_id),
    body      text NOT NULL,
    posted_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    edited_at timestamp,
    PRIMARY KEY (thread_id, post_no),
    CHECK (edited_at >= posted_at)
);

CREATE TABLE tag (
    tag_id integer PRIMARY KEY,
    name   text NOT NULL UNIQUE
);

CREATE TABLE thread_tag (
    thread_id integer NOT NULL REFERENCES forum_thread (thread_id) ON DELETE CASCADE,
    tag_id    integer NOT NULL REFERENCES tag (tag_id) ON DELETE CASCADE,
    PRIMARY KEY (thread_id, tag_id)
);

CREATE TABLE thread_product (
    thread_id  integer NOT NULL REFERENCES forum_thread (thread_id) ON DELETE CASCADE,
    product_id integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    PRIMARY KEY (thread_id, product_id)
);

-- Articles, PC builds and comparisons

CREATE TABLE news_article (
    article_id       integer PRIMARY KEY,
    administrator_id integer NOT NULL REFERENCES administrator (user_id),
    title            text NOT NULL,
    body             text NOT NULL,
    publish_date     date NOT NULL DEFAULT CURRENT_DATE
);

CREATE TABLE article_product (
    article_id integer NOT NULL REFERENCES news_article (article_id) ON DELETE CASCADE,
    product_id integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    PRIMARY KEY (article_id, product_id)
);

CREATE TABLE pc_build (
    build_id   integer PRIMARY KEY,
    member_id  integer NOT NULL REFERENCES member (user_id),
    name       text NOT NULL,
    purpose    text,
    created_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_public  boolean NOT NULL DEFAULT false
);

CREATE TABLE build_product (
    build_id   integer NOT NULL REFERENCES pc_build (build_id) ON DELETE CASCADE,
    product_id integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    quantity   integer NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (build_id, product_id)
);

CREATE TABLE comparison (
    comparison_id integer PRIMARY KEY,
    user_id       integer REFERENCES app_user (user_id) ON DELETE SET NULL,
    created_at    timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    view_count    integer NOT NULL DEFAULT 0 CHECK (view_count >= 0),
    share_url     text NOT NULL UNIQUE
);

CREATE TABLE comparison_product (
    comparison_id    integer NOT NULL REFERENCES comparison (comparison_id) ON DELETE CASCADE,
    product_id       integer NOT NULL REFERENCES product (product_id) ON DELETE CASCADE,
    display_position integer NOT NULL CHECK (display_position > 0),
    PRIMARY KEY (comparison_id, product_id),
    UNIQUE (comparison_id, display_position)
);

-- Derived values are calculated from the source rows when queried:
-- average_rating from review, average_benchmark_score and percentile from scores,
-- helpful_count from review_vote, and total_price from build quantities and offers.
--
-- Rules to check when adding or changing data:
-- Each product has exactly one subtype; each storage drive is an SSD or HDD.
-- Each user has at least one role and can hold several roles.
-- CPU and GPU architectures must match the hardware type.
-- Each cooler needs a socket, each board a memory standard and an interface,
-- each case a form factor, and each power supply a connector.
-- Each retailer operates in a country, each OS has a release, each forum category
-- has a moderator, and each thread has an opening post numbered 1.
-- Each article and build includes a product; a comparison needs two distinct products.

COMMIT;
