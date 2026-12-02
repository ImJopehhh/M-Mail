package net.mappleproject.mmail.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class DatabaseManager {

    public enum Dialect {
        SQLITE,
        MYSQL
    }

    private final Dialect dialect;
    private final HikariDataSource dataSource;
    private final ExecutorService executor;
    private final Logger logger;

    private DatabaseManager(Dialect dialect, HikariDataSource dataSource, int workerThreads, Logger logger) {
        this.dialect = dialect;
        this.dataSource = dataSource;
        this.logger = logger;
        this.executor = Executors.newFixedThreadPool(workerThreads, runnable -> {
            Thread thread = new Thread(runnable, "MMail-DB-Worker");
            thread.setDaemon(true);
            return thread;
        });
    }

    public static DatabaseManager forSqlite(File dbFile, Logger logger) {
        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        HikariConfig config = new HikariConfig();
        config.setPoolName("MMail-SQLite");
        config.setDriverClassName("org.sqlite.JDBC");
        config.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
        config.setMaximumPoolSize(1);
        config.setConnectionTimeout(10_000L);
        config.addDataSourceProperty("journal_mode", "WAL");
        config.addDataSourceProperty("synchronous", "NORMAL");
        config.addDataSourceProperty("busy_timeout", "5000");
        config.addDataSourceProperty("foreign_keys", "true");
        return new DatabaseManager(Dialect.SQLITE, new HikariDataSource(config), 1, logger);
    }

    public static DatabaseManager forMysql(String host, int port, String database,
                                           String username, String password, boolean useSsl,
                                           int poolSize, Logger logger) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("MMail-MySQL");
        config.setDriverClassName("com.mysql.cj.jdbc.Driver");
        config.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useSSL=" + useSsl + "&allowPublicKeyRetrieval=true&useUnicode=true&characterEncoding=utf8");
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(Math.max(2, poolSize));
        config.setMinimumIdle(Math.min(2, Math.max(2, poolSize)));
        config.setConnectionTimeout(10_000L);
        config.setMaxLifetime(1_800_000L);
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        return new DatabaseManager(Dialect.MYSQL, new HikariDataSource(config), Math.max(2, Math.min(4, poolSize)), logger);
    }

    public void initialize() throws SQLException {
        try (Connection conn = getConnection()) {
            if (dialect == Dialect.SQLITE) {
                try (Statement st = conn.createStatement()) {
                    st.execute("PRAGMA journal_mode=WAL;");
                    st.execute("PRAGMA synchronous=NORMAL;");
                    st.execute("PRAGMA busy_timeout=5000;");
                    st.execute("PRAGMA foreign_keys=ON;");
                }
            }
            SchemaMigrator.migrate(conn, dialect);
        }
    }

    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    public Dialect getDialect() {
        return dialect;
    }

    public ExecutorService getExecutor() {
        return executor;
    }

    public Logger getLogger() {
        return logger;
    }

    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
