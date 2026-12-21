// OnDelete.java
package dev.jorm.annotations;

public enum OnDelete {
    RESTRICT("RESTRICT"), CASCADE("CASCADE"), SET_NULL("SET NULL");

    private final String sql;
    OnDelete(String sql) { this.sql = sql; }
    public String sql() { return sql; }
}