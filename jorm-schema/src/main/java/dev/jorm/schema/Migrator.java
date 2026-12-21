// Migrator.java
package dev.jorm.schema;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;

/** Applies pending migrations, each in its own transaction, and records them with a checksum. */
public final class Migrator {
    private static final long LOCK_KEY = 7_274_001L;   // advisory lock so two runners can't collide
    private static final String CREATE_TABLE = """
        CREATE TABLE IF NOT EXISTS _jorm_migrations (
          name       text PRIMARY KEY,
          checksum   text NOT NULL,
          applied_at timestamptz NOT NULL DEFAULT now()
        )""";

    private final DataSource dataSource;

    public Migrator(DataSource dataSource) { this.dataSource = Objects.requireNonNull(dataSource); }

    /** Returns the names of the migrations that were applied (empty if already up to date). */
    public List<String> apply(Path dir) throws IOException, SQLException {
        List<Migration> files = Migrations.list(dir);
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(true);
            exec(c, "SELECT pg_advisory_lock(" + LOCK_KEY + ")");
            try {
                exec(c, CREATE_TABLE);
                Map<String, String> applied = loadApplied(c);
                verify(files, applied);

                List<String> done = new ArrayList<>();
                for (Migration m : files) {
                    if (applied.containsKey(m.name())) continue;
                    run(c, m);
                    done.add(m.name());
                }
                return done;
            } finally {
                exec(c, "SELECT pg_advisory_unlock(" + LOCK_KEY + ")");
            }
        }
    }

    private static void verify(List<Migration> files, Map<String, String> applied) {
        Map<String, Migration> byName = new HashMap<>();
        for (Migration m : files) byName.put(m.name(), m);

        for (Map.Entry<String, String> e : applied.entrySet()) {
            Migration m = byName.get(e.getKey());
            if (m == null) {
                throw new IllegalStateException("Migration '" + e.getKey()
                    + "' is recorded as applied but its file is missing from the migrations folder");
            }
            if (!m.checksum().equals(e.getValue())) {
                throw new IllegalStateException("Migration '" + e.getKey()
                    + "' was edited after it was applied (checksum mismatch). "
                    + "Never edit an applied migration; add a new one instead.");
            }
        }
    }

    private static void run(Connection c, Migration m) throws SQLException {
        c.setAutoCommit(false);
        try (Statement st = c.createStatement()) {
            st.execute(m.sql());
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO _jorm_migrations (name, checksum) VALUES (?, ?)")) {
                ps.setString(1, m.name());
                ps.setString(2, m.checksum());
                ps.executeUpdate();
            }
            c.commit();
        } catch (SQLException | RuntimeException e) {
            c.rollback();
            throw new SQLException("Migration " + m.name() + " failed and was rolled back: " + e.getMessage(), e);
        } finally {
            c.setAutoCommit(true);
        }
    }

    private static Map<String, String> loadApplied(Connection c) throws SQLException {
        Map<String, String> out = new LinkedHashMap<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT name, checksum FROM _jorm_migrations ORDER BY name")) {
            while (rs.next()) out.put(rs.getString(1), rs.getString(2));
        }
        return out;
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement()) { st.execute(sql); }
    }
}