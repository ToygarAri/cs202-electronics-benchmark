-- Optional fictional data. Load once into a fresh project database.
BEGIN;

INSERT INTO currency VALUES ('USD','US Dollar','$',1), ('EUR','Euro','EUR',1.09);
INSERT INTO country VALUES ('US','United States','North America','USD'), ('DE','Germany','Europe','EUR');
INSERT INTO manufacturer VALUES
 (1,'Aster Labs',NULL,2008,'US'), (2,'Northstar Systems',NULL,2013,'US'),
 (3,'Kern Electronics',NULL,1998,'DE');
INSERT INTO brand VALUES
 (1,'Aster','Performance',1), (2,'Northstar','Mainstream',2), (3,'Kern','Enthusiast',3);
INSERT INTO socket VALUES (1,'A5',1718,2022), (2,'N7',1700,2023);
INSERT INTO chipset VALUES (1,'A650','4.0',true,1,1), (2,'N760','4.0',false,2,2);
INSERT INTO architecture VALUES
 (1,'Aster Core 4','CPU',5,2022,'x86-64',1), (2,'Northstar Arc','CPU',7,2023,'x86-64',2),
 (3,'Kern Vector','GPU',5,2024,NULL,3);
INSERT INTO memory_standard VALUES (1,'DDR5',4800,1.1), (2,'DDR4',2133,1.2);
INSERT INTO hardware_interface VALUES (1,'PCIe 4.0 x16',31.508),(2,'M.2 PCIe 4.0 x4',7.877),(3,'SATA III',0.6);
INSERT INTO form_factor VALUES (1,'ATX',305,244),(2,'Micro-ATX',244,244);
INSERT INTO power_connector VALUES (1,'PCIe 8-pin',8,150),(2,'ATX 24-pin',24,150);

INSERT INTO product VALUES
 (1,1,'Aster Core 760','2024-01-16',229,'active'),
 (2,2,'Northstar N7-125','2024-02-05',199,'active'),
 (3,1,'Aster Core 790','2024-03-12',379,'active'),
 (4,3,'Kern Vector G60','2024-04-02',319,'active'),
 (5,3,'Kern Vector G80','2024-06-07',499,'active'),
 (6,1,'Aster A650 Studio','2024-01-08',179,'active'),
 (7,2,'Northstar N760 Compact','2024-02-01',129,'active'),
 (8,3,'Kern DDR5 32 GB Kit','2024-01-17',99,'active'),
 (9,3,'Kern Swift 1 TB','2024-07-15',89,'active'),
 (10,2,'Northstar Archive 4 TB','2023-05-15',105,'active'),
 (11,3,'Kern Bronze 650','2023-11-06',79,'active'),
 (12,1,'Aster Tower 160','2024-04-08',49,'active'),
 (13,2,'Northstar Mesh 500','2024-02-19',85,'active'),
 (14,2,'Northstar Glide Mouse','2024-07-02',49,'active'),
 (15,1,'Aster Core 810',NULL,NULL,'upcoming'),
 (16,2,'Northstar DDR4 16 GB Kit','2023-02-06',45,'active');
INSERT INTO cpu VALUES
 (1,1,1,6,12,3.8,5.1,32,65,true),(2,2,2,6,12,3.5,4.8,24,65,true),
 (3,1,1,12,24,3.7,5.5,64,120,true),(15,1,1,NULL,NULL,NULL,NULL,NULL,NULL,NULL);
INSERT INTO gpu VALUES (4,3,1,8,'GDDR6',1800,2390,128,155),(5,3,1,16,'GDDR6',1850,2540,256,255);
INSERT INTO motherboard VALUES (6,1,1,1,4,128,3,true),(7,2,2,2,2,64,1,false);
INSERT INTO ram VALUES (8,1,32,6000,30,2,true),(16,2,16,3200,16,2,false);
INSERT INTO storage VALUES (9,2,1000,'M.2 2280'),(10,3,4000,'3.5 inch');
INSERT INTO ssd VALUES (9,7000,6000,'TLC',true);
INSERT INTO hdd VALUES (10,5400,256,'CMR');
INSERT INTO power_supply VALUES (11,650,'80 PLUS Bronze','Semi-modular',120);
INSERT INTO cpu_cooler VALUES (12,'Air',120,160,27);
INSERT INTO pc_case VALUES (13,360,169,3,'Tempered glass');
INSERT INTO peripheral VALUES (14,'mouse',true,'USB receiver',false);
INSERT INTO cooler_socket VALUES (12,1,true);
INSERT INTO motherboard_memory_standard VALUES (6,1,6400),(7,2,3200);
INSERT INTO motherboard_interface VALUES (6,1,2),(6,2,3),(6,3,4),(7,1,1),(7,2,1),(7,3,2);
INSERT INTO case_form_factor VALUES (13,1),(13,2);
INSERT INTO power_supply_connector VALUES (11,1,2),(11,2,1);
INSERT INTO gpu_connector VALUES (4,1,1),(5,1,2);

INSERT INTO firmware_version VALUES
 (6,'1.10','2024-03-05','Improves startup stability with high-speed memory.',false),
 (6,'1.20 beta','2024-06-18','Adds support for an upcoming processor family.',true);
INSERT INTO known_issue VALUES
 (8,1,'Slow first startup','Memory training took longer on older motherboard firmware.','low','2024-02-10','fixed');
INSERT INTO firmware_fix VALUES (6,'1.10',8,1);

INSERT INTO app_user(user_id,username,email,password_hash) VALUES
 (1,'demo','demo@example.test','pbkdf2-sha256$600000$Y3MyMDItZGVtby11c2VyIQ==$d9528J0KvsMhWURU0kuxHn2HlQVQ7JW8zcV3uPL0BP0='),
 (2,'demo-mod','moderator@example.test','pbkdf2-sha256$600000$Y3MyMDItZGVtby1tb2QhIQ==$6dG/sDCTOVS6eoZ5WIBj5neZ1eUwO+QrbdQvsiK+iTM='),
 (3,'demo-admin','administrator@example.test','pbkdf2-sha256$600000$Y3MyMDItZGVtby1hZG1pbg==$KvGm/abnhAL1Ff3COM0HiVv4Rp1kzKyKUTz4F7fwTr0=');
INSERT INTO member(user_id,plan_id,is_verified) VALUES (1,-1,false),(2,-1,true),(3,-2,true);
INSERT INTO moderator(user_id) VALUES (2);
INSERT INTO administrator VALUES (3,1,'Catalog');
INSERT INTO notification(notification_id,user_id,message,type)
VALUES (1,1,'Your demo workspace is ready. Open Builds to see a sample parts list.','Welcome');

INSERT INTO test_category VALUES
 (1,'Desktop','Weighted percentile'),(2,'Gaming','Weighted percentile'),(3,'Workstation','Weighted percentile');
INSERT INTO benchmark_test VALUES
 (1,1,'Single-core compute','points',true,'Synthetic single-threaded task.',1),
 (2,2,'Raster scene','fps',true,'Synthetic 1440p scene.',1),
 (3,3,'Render time','seconds',false,'Time to render a fixed reference scene.',1.5),
 (4,1,'Sequential drive read','MB/s',true,'Synthetic large-file transfer.',1);
INSERT INTO operating_system VALUES (1,'Windows 11','Microsoft','Windows'),(2,'Ubuntu','Canonical','Linux');
INSERT INTO os_release VALUES (1,'24H2','26100','2024-10-01',false),(2,'24.04','24.04','2024-04-25',true);
INSERT INTO scores VALUES
 (1,1,1,'24H2',1900),(2,1,1,'24H2',1780),(3,1,1,'24H2',2040),
 (1,1,2,'24.04',1920),(2,1,2,'24.04',1760),(3,1,2,'24.04',2070),
 (4,2,1,'24H2',112),(5,2,1,'24H2',158),(4,2,2,'24.04',108),(5,2,2,'24.04',152),
 (1,3,1,'24H2',81),(2,3,1,'24H2',99),(3,3,1,'24H2',48),
 (9,4,1,'24H2',6800),(10,4,1,'24H2',185);

INSERT INTO retailer VALUES (1,'Sample Parts US',NULL,95,'USD'),(2,'Sample Parts EU',NULL,94,'EUR');
INSERT INTO retailer_country VALUES (1,'US',true),(2,'DE',true);
INSERT INTO offer(retailer_id,product_id,price,product_url,in_stock)
SELECT 1,product_id,launch_price*0.95,'https://example.com/',true FROM product WHERE launch_price IS NOT NULL;
INSERT INTO offer(retailer_id,product_id,price,product_url,in_stock)
VALUES (2,1,205,'https://example.com/',true),(2,4,295,'https://example.com/',false);
INSERT INTO price_history(price_record_id,retailer_id,product_id,price,recorded_date,in_stock) VALUES
 (1,1,1,229,CURRENT_TIMESTAMP-interval '30 days',true),
 (2,1,1,224,CURRENT_TIMESTAMP-interval '15 days',true),
 (3,1,1,217.55,CURRENT_TIMESTAMP,true);
INSERT INTO deal VALUES (1,1,1,'Demo CPU offer',5,CURRENT_DATE-3,CURRENT_DATE+7,'DEMO5');
INSERT INTO price_alert(member_id,retailer_id,product_id,target_price) VALUES (1,1,1,199);

INSERT INTO review(review_id,member_id,product_id,title,body,rating) VALUES
 (1,1,1,'A good fit for a quiet build','The six-core demo model ran well with the Tower 160 cooler.',4),
 (2,2,1,'Fast daily performance','The sample system felt responsive across desktop applications.',5);
INSERT INTO review_vote(member_id,review_id,is_helpful) VALUES (2,1,true);
INSERT INTO review_comment(review_id,comment_no,member_id,body) VALUES (1,1,2,'Which memory kit did you use?');
INSERT INTO content_report(report_id,member_id,review_id,reason,status)
VALUES (1,1,2,'Example report included to exercise the moderation workflow.','open');

INSERT INTO forum_category VALUES
 (1,'Build advice','Ask the community about putting together a PC.',1),
 (2,'Benchmark discussion','Discuss tests and benchmark results.',2);
INSERT INTO forum_moderator(forum_id,moderator_id) VALUES (1,2),(2,2);
INSERT INTO forum_thread(thread_id,forum_id,member_id,title)
VALUES (1,1,1,'Choosing a quiet cooler');
INSERT INTO forum_post(thread_id,post_no,member_id,body)
VALUES (1,1,1,'I am pairing the Aster Core 760 with the Tower 160. Has anyone tried this combination?');
INSERT INTO tag VALUES (1,'cooling');
INSERT INTO thread_tag VALUES (1,1);
INSERT INTO thread_product VALUES (1,1),(1,12);
INSERT INTO news_article(article_id,administrator_id,title,body)
VALUES (1,3,'Welcome to Electronics Benchmark','Browse the demo catalog and compare sample scores across operating systems.');
INSERT INTO article_product VALUES (1,1),(1,2);
INSERT INTO pc_build(build_id,member_id,name,purpose,is_public) VALUES (1,1,'Quiet desktop','Everyday desktop and gaming',true);
INSERT INTO build_product VALUES (1,1,1),(1,4,1),(1,6,1),(1,8,1),(1,9,1),(1,11,1),(1,12,1),(1,13,1);
INSERT INTO comparison(comparison_id,user_id,share_url) VALUES (1,1,'comparison-demo');
INSERT INTO comparison_product VALUES (1,1,1),(1,2,2);

COMMIT;
