package dev.jorm.schema;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;

/** Compares the migrations folder with what the database says has been applied. Read-only. */
public final class MigrationStatus {
    private MigrationStatus() {}

    public enum State {
        APPLIED,   // applied, and the file is unchanged
        PENDING,   // not applied yet
        EDITED,    // applied, but the file was changed afterwards
        MISSING    // applied, but the file no longer exists
    }

    public record Entry(String name, State state) {}

    public static List<Entry> check(DataSource dataSource, Path dir) throws IOException, SQLException {
        List<Migration> files = Migrations.list(dir);
        Map<String, String> applied = new LinkedHashMap<>();

        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            boolean tableExists;
            try (ResultSet rs = st.executeQuery("SELECT to_regclass('_jorm_migrations')")) {
                rs.next();
                tableExists = rs.getString(1) != null;
            }
            if (tableExists) {
                try (ResultSet rs = st.executeQuery("SELECT name, checksum FROM _jorm_migrations ORDER BY name")) {
                    while (rs.next()) applied.put(rs.getString(1), rs.getString(2));
                }
            }
        }

        List<Entry> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Migration m : files) {
            seen.add(m.name());
            String checksum = applied.get(m.name());
            if (checksum == null) out.add(new Entry(m.name(), State.PENDING));
            else if (checksum.equals(m.checksum())) out.add(new Entry(m.name(), State.APPLIED));
            else out.add(new Entry(m.name(), State.EDITED));
        }
        for (String name : applied.keySet()) {
            if (!seen.contains(name)) out.add(new Entry(name, State.MISSING));
        }
        return out;
    }
}