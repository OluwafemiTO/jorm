// ColumnDef.java  (replace)
package dev.jorm.schema;

public record ColumnDef(String name, String type, boolean nullable, boolean generated,
                        boolean unique, String defaultExpr, String renamedFrom) {}