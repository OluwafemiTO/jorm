package dev.jorm.runtime;
import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class Db {
    private final DataSource dataSource;

    public Db(DataSource dataSource) { this.dataSource = Objects.requireNonNull(dataSource); }

    public <T> List<T> query(String sql, List<Object> params, RowMapper<T> mapper) {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, Jdbc.toJdbc(params.get(i)));
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<T> out = new ArrayList<>();
                while (rs.next()) out.add(mapper.map(rs));
                return out;
            }
        } catch (SQLException e) {
            throw new JormException("Query failed: " + sql, e);
        }
    }

    /** Runs INSERT/UPDATE/DELETE and returns the number of affected rows. */
    public int execute(String sql, List<Object> params) {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, Jdbc.toJdbc(params.get(i)));
            }
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new JormException("Statement failed: " + sql, e);
        }
    }

    public <T> T queryOne(String sql, List<Object> params, RowMapper<T> mapper) {
        List<T> rows = query(sql, params, mapper);
        if (rows.isEmpty()) throw new JormException("Expected one row but got none: " + sql);
        return rows.get(0);
    }

    /** Runs a SQL script found on the classpath. */
    public void runResource(String path) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new JormException("Resource not found on classpath: " + path);
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
                st.execute(sql);
            }
        } catch (IOException | SQLException e) {
            throw new JormException("Failed to run " + path, e);
        }
    }
}
