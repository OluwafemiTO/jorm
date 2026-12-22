package dev.jorm.runtime;

import javax.sql.DataSource;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

public final class Db {
    private final DataSource dataSource; // null inside a transaction
    private final Connection pinned; // non-null inside a transaction

    public Db(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
        this.pinned = null;
    }

    private Db(Connection pinned) {
        this.dataSource = null;
        this.pinned = pinned;
    }

    public <T> List<T> query(String sql, List<Object> params, RowMapper<T> mapper) {
        return withConnection(sql, c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                bind(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    List<T> out = new ArrayList<>();
                    while (rs.next())
                        out.add(mapper.map(rs));
                    return out;
                }
            }
        });
    }

    public <T> T queryOne(String sql, List<Object> params, RowMapper<T> mapper) {
        List<T> rows = query(sql, params, mapper);
        if (rows.isEmpty())
            throw new JormException("Expected one row but got none: " + sql);
        return rows.get(0);
    }

    /** Runs INSERT/UPDATE/DELETE and returns the number of affected rows. */
    public int execute(String sql, List<Object> params) {
        return withConnection(sql, c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                bind(ps, params);
                return ps.executeUpdate();
            }
        });
    }

    /**
     * Runs the work on one connection in one transaction: commits if it returns,
     * rolls back if it throws.
     * Called inside a transaction, it simply joins it.
     */
    public <T> T transaction(Function<Db, T> work) {
        if (pinned != null)
            return work.apply(this);

        try (Connection c = dataSource.getConnection()) {
            boolean previousAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                T result = work.apply(new Db(c));
                c.commit();
                return result;
            } catch (RuntimeException | Error e) {
                rollbackQuietly(c, e);
                throw e;
            } catch (SQLException e) {
                rollbackQuietly(c, e);
                throw new JormException("Commit failed", e);
            } finally {
                try {
                    c.setAutoCommit(previousAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException e) {
            throw new JormException("Could not start or finish the transaction", e);
        }
    }

    // ---------- internals ----------

    private <R> R withConnection(String sql, SqlFunction<Connection, R> work) {
        Connection c = null;
        try {
            c = pinned != null ? pinned : dataSource.getConnection();
            return work.apply(c);
        } catch (SQLException e) {
            throw new JormException("Query failed: " + sql, e);
        } finally {
            // a pinned connection belongs to the transaction, so only close ones we opened
            if (pinned == null && c != null) {
                try {
                    c.close();
                } catch (SQLException ignored) {
                }
            }
        }
    }

    private static void bind(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            ps.setObject(i + 1, Jdbc.toJdbc(params.get(i)));
        }
    }

    private static void rollbackQuietly(Connection c, Throwable cause) {
        try {
            c.rollback();
        } catch (SQLException e) {
            cause.addSuppressed(e);
        }
    }

    @FunctionalInterface
    private interface SqlFunction<A, R> {
        R apply(A a) throws SQLException;
    }
}