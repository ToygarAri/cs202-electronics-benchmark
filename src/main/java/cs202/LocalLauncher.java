package cs202;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/** Starts an isolated PostgreSQL instance for the optional Windows launcher. */
public final class LocalLauncher {
    private static final String HOST = "127.0.0.1";
    private static final String OWNER = "cs202_local";

    private LocalLauncher() {}

    public static void main(String[] args) {
        try {
            if (args.length != 2 || (!args[1].isEmpty() && !args[1].equalsIgnoreCase("demo"))) {
                throw new IllegalArgumentException("Run the start file with no argument or with demo.");
            }
            launch(Path.of(args[0]).toAbsolutePath(), args[1].equalsIgnoreCase("demo"));
        } catch (Exception error) {
            System.err.println(error.getMessage());
            System.exit(1);
        }
    }

    private static void launch(Path jar, boolean demo) throws Exception {
        Path bin = findPostgres();
        Path state = Path.of(".benchmark-local").toAbsolutePath();
        Path cluster = state.resolve("pgdata");
        Path log = state.resolve("postgres.log");
        Path passwordFile = state.resolve("database-password.txt");
        Files.createDirectories(state);

        try (FileChannel lockFile = FileChannel.open(state.resolve("launcher.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = lockFile.tryLock()) {
            if (lock == null) {
                throw new IOException("Electronics Benchmark is already running from this folder.");
            }
            if (Files.notExists(passwordFile)) {
                byte[] random = new byte[24];
                new SecureRandom().nextBytes(random);
                Files.writeString(passwordFile, Base64.getUrlEncoder().withoutPadding().encodeToString(random)
                        + System.lineSeparator(), StandardOpenOption.CREATE_NEW);
            }
            String password = Files.readString(passwordFile).strip();
            if (Files.notExists(cluster.resolve("PG_VERSION"))) {
                System.out.println("Setting up the local database for this copy of Electronics Benchmark...");
                run("Initialize PostgreSQL", bin.resolve("initdb.exe").toString(), "-D", cluster.toString(),
                        "-U", OWNER, "--auth=scram-sha-256", "--encoding=UTF8", "--locale=C",
                        "--pwfile=" + passwordFile);
            }

            int port;
            try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
                port = socket.getLocalPort();
            }
            String pgCtl = bin.resolve("pg_ctl.exe").toString();
            String database = demo ? "benchmark_demo" : "benchmark_real";
            String baseUrl = "jdbc:postgresql://" + HOST + ":" + port + "/";
            AtomicBoolean running = new AtomicBoolean();
            Thread cleanup = new Thread(() -> stopPostgres(pgCtl, cluster, running), "Stop local PostgreSQL");
            Runtime.getRuntime().addShutdownHook(cleanup);
            try {
                run("Start PostgreSQL. See " + log + " for startup details", pgCtl, "-D", cluster.toString(),
                        "-l", log.toString(), "-o", "-h " + HOST + " -p " + port, "-w", "-t", "45", "start");
                running.set(true);
                prepareDatabase(bin, port, database, baseUrl, password, demo);

                String java = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
                ProcessBuilder desktop = new ProcessBuilder(java, "-jar", jar.toString()).inheritIO();
                desktop.environment().put("BENCHMARK_DB_URL", baseUrl + database);
                desktop.environment().put("BENCHMARK_DB_USER", OWNER);
                desktop.environment().put("BENCHMARK_DB_PASSWORD", password);
                if (desktop.start().waitFor() != 0) {
                    throw new IOException("Electronics Benchmark exited with an error.");
                }
            } finally {
                stopPostgres(pgCtl, cluster, running);
                Runtime.getRuntime().removeShutdownHook(cleanup);
            }
        }
    }

    private static void prepareDatabase(Path bin, int port, String database, String baseUrl,
            String password, boolean demo) throws Exception {
        try (var connection = DriverManager.getConnection(baseUrl + "postgres", OWNER, password);
             var select = connection.prepareStatement("SELECT EXISTS (SELECT FROM pg_database WHERE datname=?)")) {
            select.setString(1, database);
            try (var rows = select.executeQuery()) {
                rows.next();
                if (!rows.getBoolean(1)) {
                    try (var create = connection.createStatement()) {
                        create.executeUpdate("CREATE DATABASE " + database);
                    }
                }
            }
        }

        if (!check(baseUrl + database, password, "SELECT to_regclass('public.product') IS NOT NULL")) {
            importScript(bin, port, database, password, "benchmark.sql");
        }
        if (!check(baseUrl + database, password, "SELECT to_regclass('public.catalog_product') IS NOT NULL")) {
            importScript(bin, port, database, password, "application.sql");
        }
        if (!check(baseUrl + database, password, "SELECT EXISTS (SELECT FROM public.product)")) {
            System.out.println("Loading the " + (demo ? "demo" : "real hardware") + " dataset...");
            importScript(bin, port, database, password, demo ? "demo.sql" : "data.sql");
        }
        if (!demo && !check(baseUrl + database, password,
                "SELECT EXISTS (SELECT FROM public.app_user WHERE username='real-admin')")) {
            importScript(bin, port, database, password, "real-admin.sql");
        }
    }

    private static boolean check(String url, String password, String sql) throws Exception {
        try (var connection = DriverManager.getConnection(url, OWNER, password);
             var statement = connection.createStatement();
             var result = statement.executeQuery(sql)) {
            result.next();
            return result.getBoolean(1);
        }
    }

    private static void importScript(Path bin, int port, String database, String password, String name)
            throws IOException, InterruptedException {
        ProcessBuilder psql = new ProcessBuilder(bin.resolve("psql.exe").toString(), "-X", "-w", "-q",
                "-h", HOST, "-p", Integer.toString(port), "-U", OWNER, "-d", database,
                "-v", "ON_ERROR_STOP=1", "-f", Path.of("database", name).toString()).inheritIO();
        psql.environment().put("PGPASSWORD", password);
        if (psql.start().waitFor() != 0) {
            throw new IOException("Could not load database/" + name + ". See the PostgreSQL message above.");
        }
    }

    private static Path findPostgres() throws IOException {
        String override = System.getenv("BENCHMARK_PG_BIN");
        if (override != null && !override.isBlank()) {
            Path path = Path.of(override).toAbsolutePath();
            if (!hasPostgres(path)) {
                throw new IOException("BENCHMARK_PG_BIN must point to an installed PostgreSQL bin directory.");
            }
            return path;
        }
        List<Path> candidates = new ArrayList<>();
        String programFiles = System.getenv("ProgramFiles");
        if (programFiles != null) {
            Path installations = Path.of(programFiles, "PostgreSQL");
            if (Files.isDirectory(installations)) {
                try (var directories = Files.list(installations)) {
                    directories.filter(Files::isDirectory)
                            .sorted(Comparator.comparingInt(LocalLauncher::postgresMajor).reversed())
                            .map(path -> path.resolve("bin")).forEach(candidates::add);
                }
            }
        }
        String path = System.getenv().getOrDefault("PATH", "");
        for (String candidate : path.split(Pattern.quote(File.pathSeparator))) {
            if (!candidate.isBlank()) {
                candidates.add(Path.of(candidate.replace("\"", "")));
            }
        }
        return candidates.stream().filter(LocalLauncher::hasPostgres).findFirst()
                .orElseThrow(() -> new IOException("Install PostgreSQL or set BENCHMARK_PG_BIN to its bin folder."));
    }

    private static int postgresMajor(Path path) {
        try {
            return Integer.parseInt(path.getFileName().toString());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static boolean hasPostgres(Path path) {
        return List.of("postgres.exe", "pg_ctl.exe", "initdb.exe", "psql.exe").stream()
                .allMatch(name -> Files.isRegularFile(path.resolve(name)));
    }

    private static void run(String operation, String... command) throws IOException, InterruptedException {
        if (new ProcessBuilder(command).inheritIO().start().waitFor() != 0) {
            throw new IOException(operation + " failed.");
        }
    }

    private static void stopPostgres(String pgCtl, Path cluster, AtomicBoolean running) {
        if (running.compareAndSet(true, false)) {
            try {
                run("Stop PostgreSQL", pgCtl, "-D", cluster.toString(), "-m", "fast", "-w", "stop");
            } catch (IOException failure) {
                System.err.println(failure.getMessage());
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
