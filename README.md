# Electronics Benchmark

CS 202 database project. The desktop interface uses Java Swing and AWT. The application uses JDBC to read and update a PostgreSQL database based on the project’s earlier ER and relational designs.

## Start with one click on Windows

Use GitHub’s **Code → Download ZIP**, then choose **Extract All** in File Explorer. Open the extracted folder and double-click `Start Electronics Benchmark.cmd` next to `electronics-benchmark-1.0.0.jar`. Use a PC with Java 17 or newer and PostgreSQL installed. The launcher starts its own local PostgreSQL instance, imports the real dataset the first time, and opens the app. It saves changes in the `.benchmark-local` folder alongside the launcher. Close the app to stop that PostgreSQL instance.

To open the demo dataset with the same launcher, pass `demo` in PowerShell as shown below. The demo uses a separate database.

```powershell
& '.\Start Electronics Benchmark.cmd' demo
```

Set `BENCHMARK_PG_BIN` to the PostgreSQL `bin` directory if the launcher cannot locate your installation.

To try Administration with the local real dataset, sign in as `real-admin` with password `BenchmarkReal202!`. The launcher can add this starter account when you reopen an existing real database.

## Run with the demo database

You need Java 17 or newer and a running PostgreSQL server. The repository includes an executable JAR with the PostgreSQL JDBC driver.

1. Extract the ZIP and open a terminal in the extracted project folder.
2. Create a fresh database and run the SQL scripts in order. These commands assume a local server on port 5432 and a database role named `postgres`. Use the credentials for your own installation.

    ```sh
    createdb -h localhost -U postgres benchmark
    psql -h localhost -U postgres -d benchmark -v ON_ERROR_STOP=1 -f database/benchmark.sql -f database/application.sql -f database/demo.sql
    ```

    In pgAdmin, create a fresh `benchmark` database, then open and execute each script in its Query Tool in the same order. In both setups, `demo.sql` is optional. It loads fictional hardware, scores and retailers into an otherwise empty database.

3. Start the app.

    ```sh
    java -jar electronics-benchmark-1.0.0.jar
    ```

    If the connection form opens, enter `jdbc:postgresql://localhost:5432/benchmark`, your PostgreSQL username and your PostgreSQL password. Use a different host, port, database or username when your server requires one. Environment variables `BENCHMARK_DB_URL`, `BENCHMARK_DB_USER` and `BENCHMARK_DB_PASSWORD` can supply those settings at launch.

4. Browse the catalog as a guest or sign in with one of the fictional demo accounts. The shared demo password is `Benchmark202!`.

| Username | Access |
| --- | --- |
| `demo` | Member, with an example build, alert and comparison |
| `demo-mod` | Member and moderator, assigned to both demo forums |
| `demo-admin` | Member and administrator |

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

## Load the team dataset

`database/data.sql` holds the real hardware dataset. Load it into a new database in place of `database/demo.sql`. Do not load both into the same database, because their IDs overlap.

```sh
createdb -h localhost -U postgres benchmark_real
psql -h localhost -U postgres -d benchmark_real -v ON_ERROR_STOP=1 -f database/benchmark.sql -f database/application.sql -f database/data.sql -f database/real-admin.sql
```

In pgAdmin, create the `benchmark_real` database, then open and execute the four scripts in the same order. In the app's connection form, use `jdbc:postgresql://localhost:5432/benchmark_real`. For an existing real-data database, run `database/real-admin.sql` on its own to add the local starter account.

`benchmark.sql` is the original assignment DDL and `application.sql` adds the desktop app’s schema changes, views, indexes, triggers and starter membership plans.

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
