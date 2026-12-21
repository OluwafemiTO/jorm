package dev.jorm.runtime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public final class Jdbc {
    private Jdbc() {}

    /** Convert a Java value to something the JDBC driver understands. */
    public static Object toJdbc(Object v) {
        if (v instanceof Instant i) return OffsetDateTime.ofInstant(i, ZoneOffset.UTC);
        return v;
    }

    /** Read a column as the given Java type. Returns null for SQL NULL. */
    public static <T> T get(ResultSet rs, String column, Class<T> type) throws SQLException {
        if (type == Instant.class) {
            OffsetDateTime o = rs.getObject(column, OffsetDateTime.class);
            return type.cast(o == null ? null : o.toInstant());
        }
        return rs.getObject(column, type);
    }
}
