# Electronics Benchmark

CS 202 database project. The desktop interface uses Java Swing and AWT. The application uses JDBC to read and update a PostgreSQL database based on the project’s earlier ER and relational designs.

## Start with one click on Windows

Install Java 17 or newer and PostgreSQL on the Windows PC.

1. On GitHub, choose **Code → Download ZIP**.
2. In File Explorer, choose **Extract All**. Open the extracted folder.
3. Double-click **Start Electronics Benchmark.cmd**. The runnable JAR is already in the folder.

On the first run, the launcher creates a local PostgreSQL database and loads the real dataset of **4,001 products and 4,001 benchmark scores**. It saves your changes in `.benchmark-local` and stops its PostgreSQL instance when you close the app.

To open the separate demo database, run this from the extracted folder in PowerShell.

```powershell
& '.\Start Electronics Benchmark.cmd' demo
```

Set `BENCHMARK_PG_BIN` to the PostgreSQL `bin` directory if the launcher cannot locate your installation.

## Local test accounts

| Dataset | Username | Password | Access |
| --- | --- | --- | --- |
| Real (default) | `real-admin` | `BenchmarkReal202!` | Administrator and member |
| Demo | `demo-admin` | `Benchmark202!` | Administrator and member |
| Demo | `demo-mod` | `Benchmark202!` | Moderator and member |
| Demo | `demo` | `Benchmark202!` | Member, with an example build, alert and comparison |

Click **Sign in / Register** in the lower-left corner. After signing in with either administrator account, open **Administration** in the left sidebar. If you update an existing extracted project, the latest launcher adds `real-admin` when it opens the local real-data database.

## Set up PostgreSQL manually

Run these commands from the extracted project folder with PostgreSQL running. They assume a local server on port 5432 and a PostgreSQL role named `postgres`.

### Real database

```sh
createdb -h localhost -U postgres benchmark_real
psql -h localhost -U postgres -d benchmark_real -v ON_ERROR_STOP=1 -f database/benchmark.sql -f database/application.sql -f database/data.sql -f database/real-admin.sql
```

To add the starter administrator to an existing real database, apply `database/real-admin.sql` once.

### Demo database

```sh
createdb -h localhost -U postgres benchmark_demo
psql -h localhost -U postgres -d benchmark_demo -v ON_ERROR_STOP=1 -f database/benchmark.sql -f database/application.sql -f database/demo.sql
```

In pgAdmin, create the database you want to use, then execute its SQL files in the same order in the Query Tool. Keep the real and demo datasets in separate databases because several IDs overlap.

### Launch the JAR

Choose the database you created. This PowerShell example connects to the real database. Change `benchmark_real` to `benchmark_demo` for the demo.

```powershell
$env:BENCHMARK_DB_URL = 'jdbc:postgresql://localhost:5432/benchmark_real'
java -jar electronics-benchmark-1.0.0.jar
```

If the connection form opens, enter your PostgreSQL username and password. `BENCHMARK_DB_USER` and `BENCHMARK_DB_PASSWORD` can also supply those settings at launch.

## Try the main workflows

- **Hardware catalog** shows product specifications, compatibility data, photos where a source URL is present, firmware notes, known issues, scores, retailer offers, deals and price history. Search by model, brand or manufacturer. Select multiple rows to compare specs and matching benchmark scores.
- **Benchmark rankings** filters by category, OS release and hardware type. Percentiles compare products within the same test and OS release. The composite first averages each test across selected releases, then combines its percentiles using the test weights. Scores from single-product cohorts appear on product pages and are excluded from the composite.
- **Comparisons and builds** save ordered comparisons using a code that works within the same database. Members can save, edit and publish parts lists. Builds show compatibility warnings from the stored socket, memory, interface, form-factor and power-connector data, and estimate the total from the cheapest in-stock offers converted to USD.
- **Reviews and forums** let members write reviews, vote, comment, report reviews and start or reply to threads with tags and product links. Assigned moderators can lock threads. Moderators can resolve, dismiss or hide reported reviews.
- **Account** shows plans, earned badges, alerts and notifications. Changing plans updates the project database without billing. When an in-stock offer reaches a saved target, a PostgreSQL trigger creates an in-app notification.
- **Administration** lets administrators record scores and retail prices, publish news and send in-app notifications. Recording a price also adds a price history entry.

## Build from source

From this directory, run the following with JDK 17+ and Maven installed. Maven downloads build dependencies on the first run.

```sh
mvn clean package
java -jar target/electronics-benchmark-1.0.0.jar
```

The Windows launcher uses the build in `target/` when it is present. When publishing changes to the Java app, rebuild and update the prebuilt JAR at the repository root so it stays in sync with the source.

## Team dataset

`database/data.sql` holds the real hardware dataset. `database/benchmark.sql` is the original assignment DDL. `database/application.sql` adds the desktop app’s schema changes, views, indexes, triggers and starter membership plans.

### What the dataset contains

| Type | Products | Scores |
| --- | ---: | ---: |
| CPU | 1,391 | 1,391 |
| GPU | 442 | 442 |
| RAM | 128 | 128 |
| SSD | 1,084 | 1,084 |
| HDD | 956 | 956 |
| **Total** | **4,001** | **4,001** |

The data comes from five CSV files, one per hardware type, with a brand, model, part number, rank, benchmark value and sample count. Each type has its own test, because scores of different types are not comparable. Higher is better, which matches the ranks in the files.

**Placeholders and estimates.** The schema requires these values, but the files do not give them:

- **OS release:** the files name no OS or version, so every score uses `Unknown OS` / `Unspecified release`.
- **Score unit:** the files give a plain number. It is stored with the unit `Source score`.
- **Product status:** `active` or `discontinued` is estimated from the product's age.
- **CPU socket, CPU and GPU architecture, GPU and storage interface:** worked out from model names and part numbers. Only samples were checked. Interfaces that could not be confirmed say `not known`.
- **Manufacturer country and currency rates:** approximate background data.

**Missing values are `NULL`.** Most specs are empty because the files do not give them. RAM capacity, speed, latency and module count, and drive capacity, are filled for every product and match the model names in the files. Only 125 products (IDs 101–525) have more specs, which were looked up online. The dataset has no retailers, offers, price history or photos, so those pages are empty.

**Records not imported:**

- 95 products, because a required value was unclear or the row was in the wrong file.
- Repeated listings of the same model. Each model is stored once, and graphics cards are stored once per chip instead of once per card maker.
- USB drives, because `peripheral_type` only allows `mouse`, `keyboard` and `headset`.

### Rules for adding more data

- Insert lookup and parent rows before their dependents. For example, insert brands and manufacturers before products, and insert tests and OS releases before scores.
- Give every product one hardware subtype. Storage products also need an SSD or HDD subtype. Use the exact pairs in composite foreign keys, including an OS ID and version for scores and a retailer ID and product ID for offers.
- Use positive imported IDs below 1,000,000. The app generates IDs starting at 1,000,000. Starter plan IDs and the first-review badge use negative IDs.
- Populate the score unit and whether higher is better. Keep offer prices and alert targets in the retailer’s currency. Use a full HTTP or HTTPS image URL for photos.
- Register app users through the UI so their passwords use the app’s supported hash format. If the dataset needs a moderator or administrator, use the SQL below and assign that moderator to a forum section.

### Add staff roles to a registered account

Run these as the database owner. Replace `your_username` with a registered project account and use the role statements you need.

```sql
INSERT INTO moderator(user_id)
SELECT user_id FROM app_user WHERE username='your_username';

INSERT INTO administrator(user_id,admin_level,department)
SELECT user_id,1,'Catalog' FROM app_user WHERE username='your_username';

INSERT INTO forum_moderator(forum_id,moderator_id)
SELECT f.forum_id,u.user_id FROM forum_category f
CROSS JOIN app_user u WHERE u.username='your_username';
```

Sign out and back in to refresh the account’s role in the desktop app.
