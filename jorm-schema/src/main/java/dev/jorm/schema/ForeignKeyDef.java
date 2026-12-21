// ForeignKeyDef.java
package dev.jorm.schema;

/** onDelete is the SQL action text: RESTRICT, CASCADE or SET NULL. */
public record ForeignKeyDef(String column, String refTable, String refColumn, String onDelete) {}