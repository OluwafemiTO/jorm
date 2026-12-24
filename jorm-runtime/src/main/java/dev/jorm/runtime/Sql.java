// Sql.java  (replace)
package dev.jorm.runtime;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Builds Postgres SQL. Values always travel as bind parameters, never inside the SQL text. */
public final class Sql {
    private Sql() {}

    public static String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    public static String insertReturning(String table, List<String> columns) {
        if (columns.isEmpty()) {
            return "INSERT INTO " + quote(table) + " DEFAULT VALUES RETURNING *";
        }
        String names = columns.stream().map(Sql::quote).collect(Collectors.joining(", "));
        String marks = columns.stream().map(c -> "?").collect(Collectors.joining(", "));
        return "INSERT INTO " + quote(table) + " (" + names + ") VALUES (" + marks + ") RETURNING *";
    }

    /** An empty `columns` list selects every column. */
    public static String select(String table, List<String> columns, List<Cond> conds, List<Sort> sorts,
                                Integer take, Integer skip, List<Object> params) {
        String cols = columns.isEmpty()
            ? "*"
            : columns.stream().map(Sql::quote).collect(Collectors.joining(", "));
        StringBuilder sb = new StringBuilder("SELECT ").append(cols).append(" FROM ").append(quote(table));
        sb.append(where(conds, params));
        if (!sorts.isEmpty()) {
            sb.append(" ORDER BY ").append(sorts.stream()
                .map(s -> quote(s.column()) + (s.desc() ? " DESC" : " ASC"))
                .collect(Collectors.joining(", ")));
        }
        if (take != null) { sb.append(" LIMIT ?");  params.add(take); }
        if (skip != null) { sb.append(" OFFSET ?"); params.add(skip); }
        return sb.toString();
    }

    public static String count(String table, List<Cond> conds, List<Object> params) {
        return "SELECT COUNT(*) FROM " + quote(table) + where(conds, params);
    }

    /** SET values are added to params first, then the WHERE values, matching the order of the "?" marks. */
    public static String update(String table, Map<String, Object> changes, List<Cond> conds,
                                boolean returning, List<Object> params) {
        StringBuilder sb = new StringBuilder("UPDATE ").append(quote(table)).append(" SET ");
        int i = 0;
        for (Map.Entry<String, Object> e : changes.entrySet()) {
            if (i++ > 0) sb.append(", ");
            String col = quote(e.getKey());
            if (e.getValue() instanceof Increment inc) {
                sb.append(col).append(" = ").append(col).append(" + ?");
                params.add(inc.by());
            } else {
                sb.append(col).append(" = ?");
                params.add(e.getValue());
            }
        }
        sb.append(where(conds, params));
        if (returning) sb.append(" RETURNING *");
        return sb.toString();
    }

    public static String delete(String table, List<Cond> conds, boolean returning, List<Object> params) {
        return "DELETE FROM " + quote(table) + where(conds, params) + (returning ? " RETURNING *" : "");
    }

    private static String where(List<Cond> conds, List<Object> params) {
        if (conds.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(" WHERE ");
        for (int i = 0; i < conds.size(); i++) {
            if (i > 0) sb.append(" AND ");
            sb.append(render(conds.get(i), params));
        }
        return sb.toString();
    }

    /** Conditions ANDed together in parentheses. An empty group is always true. */
    private static String group(List<Cond> conds, List<Object> params) {
        if (conds.isEmpty()) return "TRUE";
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < conds.size(); i++) {
            if (i > 0) sb.append(" AND ");
            sb.append(render(conds.get(i), params));
        }
        return sb.append(")").toString();
    }

    @SuppressWarnings("unchecked")
    private static String render(Cond c, List<Object> params) {
        String col = c.column() == null ? null : quote(c.column());
        return switch (c.cmp()) {
            case EQ  -> bind(col + " = ?",  c.value(), params);
            case NE  -> bind(col + " <> ?", c.value(), params);
            case GT  -> bind(col + " > ?",  c.value(), params);
            case GTE -> bind(col + " >= ?", c.value(), params);
            case LT  -> bind(col + " < ?",  c.value(), params);
            case LTE -> bind(col + " <= ?", c.value(), params);
            case LIKE -> bind(col + " LIKE ?", c.value(), params);
            case ILIKE -> bind(col + " ILIKE ?", c.value(), params);
            case IS_NULL -> col + " IS NULL";
            case IS_NOT_NULL -> col + " IS NOT NULL";
            case IN, NOT_IN -> {
                Collection<?> values = (Collection<?>) c.value();
                boolean in = c.cmp() == Cmp.IN;
                if (values.isEmpty()) yield in ? "FALSE" : "TRUE";
                params.addAll(values);
                yield col + (in ? " IN (" : " NOT IN (") + "?, ".repeat(values.size() - 1) + "?)";
            }
            case OR -> {
                List<List<Cond>> branches = (List<List<Cond>>) c.value();
                if (branches.isEmpty()) yield "FALSE";      // OR of nothing matches nothing
                List<String> parts = new ArrayList<>();
                for (List<Cond> branch : branches) parts.add(group(branch, params));
                yield "(" + String.join(" OR ", parts) + ")";
            }
            case NOT -> "NOT " + group((List<Cond>) c.value(), params);
        };
    }

    private static String bind(String sql, Object value, List<Object> params) {
        params.add(value);
        return sql;
    }

    /**
     * INSERT ... ON CONFLICT (conflictColumn) DO UPDATE SET ... RETURNING *.
     * The caller has already added the insert values to params; the update values are added here.
     */
    public static String upsert(String table, List<String> insertColumns, String conflictColumn,
                                Map<String, Object> changes, List<Object> params) {
        StringBuilder sb = new StringBuilder("INSERT INTO ").append(quote(table));
        if (insertColumns.isEmpty()) {
            sb.append(" DEFAULT VALUES");
        } else {
            sb.append(" (")
              .append(insertColumns.stream().map(Sql::quote).collect(Collectors.joining(", ")))
              .append(") VALUES (")
              .append(insertColumns.stream().map(c -> "?").collect(Collectors.joining(", ")))
              .append(")");
        }
        sb.append(" ON CONFLICT (").append(quote(conflictColumn)).append(") DO UPDATE SET ");
        if (changes.isEmpty()) {
            // a no-op update, so RETURNING still gives back the existing row
            sb.append(quote(conflictColumn)).append(" = EXCLUDED.").append(quote(conflictColumn));
        } else {
            int i = 0;
            for (Map.Entry<String, Object> e : changes.entrySet()) {
                if (i++ > 0) sb.append(", ");
                sb.append(quote(e.getKey())).append(" = ?");
                params.add(e.getValue());
            }
        }
        return sb.append(" RETURNING *").toString();
    }
}