// Migration.java
package dev.jorm.schema;

/** A migration file on disk: name without ".sql", its SQL, and a SHA-256 of the SQL. */
public record Migration(String name, String sql, String checksum) {}