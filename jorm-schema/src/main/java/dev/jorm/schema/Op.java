// Op.java  (replace)
package dev.jorm.schema;

/** One schema change. Sealed so the dialect can't forget to handle a new kind. */
public sealed interface Op {
    record CreateTable(TableDef table) implements Op {}
    record DropTable(String table) implements Op {}
    record AddColumn(String table, ColumnDef column) implements Op {}
    record DropColumn(String table, String column) implements Op {}
    record AlterType(String table, String column, String type) implements Op {}
    record SetNullable(String table, String column, boolean nullable) implements Op {}
    record SetDefault(String table, String column, String defaultExpr) implements Op {}  // null = drop default
    record AddUnique(String table, String column) implements Op {}
    record DropUnique(String table, String column) implements Op {}
    record AddForeignKey(String table, ForeignKeyDef fk) implements Op {}
    record DropForeignKey(String table, String column) implements Op {}
}