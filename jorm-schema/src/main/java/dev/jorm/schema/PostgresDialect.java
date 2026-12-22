// PostgresDialect.java
package dev.jorm.schema;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public final class PostgresDialect {
    /** Lines starting with this are shown as warnings by the CLI. */
    public static final String WARNING = "-- WARNING";

    private PostgresDialect() {}

    public static String render(List<Op> ops) {
        StringBuilder sb = new StringBuilder();
        for (Op op : ops) sb.append(render(op)).append("\n\n");
        return sb.toString().stripTrailing() + "\n";
    }

    public static String render(Op op) {
        if (op instanceof Op.CreateTable o) return createTable(o.table());

        if (op instanceof Op.DropTable o) {
            return WARNING + ": destructive, deletes every row in " + o.table() + "\n"
                 + "DROP TABLE " + q(o.table()) + ";";
        }
        if (op instanceof Op.AddColumn o) return addColumn(o);

        if (op instanceof Op.DropColumn o) {
            return WARNING + ": destructive, deletes the data in " + o.table() + "." + o.column() + "\n"
                 + "ALTER TABLE " + q(o.table()) + " DROP COLUMN " + q(o.column()) + ";";
        }
        if (op instanceof Op.AlterType o) {
            return WARNING + ": changing the type of " + o.table() + "." + o.column()
                 + " rewrites the table and fails if existing values don't convert\n"
                 + "ALTER TABLE " + q(o.table()) + " ALTER COLUMN " + q(o.column())
                 + " TYPE " + o.type() + " USING " + q(o.column()) + "::" + o.type() + ";";
        }
        if (op instanceof Op.SetNullable o) {
            String sql = "ALTER TABLE " + q(o.table()) + " ALTER COLUMN " + q(o.column())
                       + (o.nullable() ? " DROP NOT NULL;" : " SET NOT NULL;");
            return o.nullable() ? sql
                : WARNING + ": fails if " + o.table() + "." + o.column() + " already contains NULLs\n" + sql;
        }
        if (op instanceof Op.SetDefault o) {
            return "ALTER TABLE " + q(o.table()) + " ALTER COLUMN " + q(o.column())
                 + (o.defaultExpr() == null ? " DROP DEFAULT;" : " SET DEFAULT " + o.defaultExpr() + ";");
        }
        if (op instanceof Op.AddUnique o) {
            return "ALTER TABLE " + q(o.table()) + " ADD CONSTRAINT " + q(uq(o.table(), o.column()))
                 + " UNIQUE (" + q(o.column()) + ");";
        }
        if (op instanceof Op.DropUnique o) {
            return "ALTER TABLE " + q(o.table()) + " DROP CONSTRAINT " + q(uq(o.table(), o.column())) + ";";
        }
        if (op instanceof Op.AddForeignKey o) {
            ForeignKeyDef fk = o.fk();
            return "ALTER TABLE " + q(o.table()) + " ADD CONSTRAINT " + q(fkName(o.table(), fk.column()))
                 + " FOREIGN KEY (" + q(fk.column()) + ") REFERENCES " + q(fk.refTable())
                 + " (" + q(fk.refColumn()) + ") ON DELETE " + fk.onDelete() + ";\n"
                 + "CREATE INDEX " + q(ixName(o.table(), fk.column())) + " ON " + q(o.table())
                 + " (" + q(fk.column()) + ");";
        }
        if (op instanceof Op.DropForeignKey o) {
            return "ALTER TABLE " + q(o.table()) + " DROP CONSTRAINT " + q(fkName(o.table(), o.column())) + ";\n"
                 + "DROP INDEX IF EXISTS " + q(ixName(o.table(), o.column())) + ";";
        }
        if (op instanceof Op.RenameTable o) {
            List<String> lines = new ArrayList<>();
            lines.add("ALTER TABLE " + q(o.from()) + " RENAME TO " + q(o.to()) + ";");
            lines.add(renameConstraint(o.to(), "pk_" + o.from(), "pk_" + o.to()));
            for (String c : o.uniqueColumns()) {
                lines.add(renameConstraint(o.to(), uq(o.from(), c), uq(o.to(), c)));
            }
            for (String c : o.fkColumns()) {
                lines.add(renameConstraint(o.to(), fkName(o.from(), c), fkName(o.to(), c)));
                lines.add(renameIndex(ixName(o.from(), c), ixName(o.to(), c)));
            }
            return String.join("\n", lines);
        }
        if (op instanceof Op.RenameColumn o) {
            List<String> lines = new ArrayList<>();
            lines.add("ALTER TABLE " + q(o.table()) + " RENAME COLUMN " + q(o.from()) + " TO " + q(o.to()) + ";");
            if (o.unique()) {
                lines.add(renameConstraint(o.table(), uq(o.table(), o.from()), uq(o.table(), o.to())));
            }
            if (o.foreignKey()) {
                lines.add(renameConstraint(o.table(), fkName(o.table(), o.from()), fkName(o.table(), o.to())));
                lines.add(renameIndex(ixName(o.table(), o.from()), ixName(o.table(), o.to())));
            }
            return String.join("\n", lines);
        }
        if (op instanceof Op.AddIndex o) {
            IndexDef ix = o.index();
            String cols = ix.columns().stream().map(PostgresDialect::q).collect(Collectors.joining(", "));
            return ix.unique()
                ? "ALTER TABLE " + q(o.table()) + " ADD CONSTRAINT " + q(ix.name()) + " UNIQUE (" + cols + ");"
                : "CREATE INDEX " + q(ix.name()) + " ON " + q(o.table()) + " (" + cols + ");";
        }
        if (op instanceof Op.DropIndex o) {
            return o.unique()
                ? "ALTER TABLE " + q(o.table()) + " DROP CONSTRAINT " + q(o.name()) + ";"
                : "DROP INDEX " + q(o.name()) + ";";
        }
        throw new IllegalStateException("Unhandled operation: " + op);
    }

    private static String createTable(TableDef t) {
        List<String> lines = new ArrayList<>();
        for (ColumnDef c : t.columns()) lines.add("  " + columnDef(c));
        for (ColumnDef c : t.columns()) {
            if (c.unique()) {
                lines.add("  CONSTRAINT " + q(uq(t.name(), c.name())) + " UNIQUE (" + q(c.name()) + ")");
            }
        }
        lines.add("  CONSTRAINT " + q("pk_" + t.name()) + " PRIMARY KEY (" + q(t.primaryKey()) + ")");
        return "CREATE TABLE " + q(t.name()) + " (\n" + String.join(",\n", lines) + "\n);";
    }

    private static String addColumn(Op.AddColumn o) {
        ColumnDef c = o.column();
        StringBuilder sb = new StringBuilder();
        if (!c.nullable() && c.defaultExpr() == null && !c.generated()) {
            sb.append(WARNING).append(": ").append(o.table()).append('.').append(c.name())
              .append(" is NOT NULL with no default, so this fails if the table already has rows\n");
        }
        sb.append("ALTER TABLE ").append(q(o.table())).append(" ADD COLUMN ").append(columnDef(c)).append(';');
        if (c.unique()) {
            sb.append("\nALTER TABLE ").append(q(o.table())).append(" ADD CONSTRAINT ")
              .append(q(uq(o.table(), c.name()))).append(" UNIQUE (").append(q(c.name())).append(");");
        }
        return sb.toString();
    }

    private static String columnDef(ColumnDef c) {
        StringBuilder sb = new StringBuilder(q(c.name())).append(' ').append(c.type());
        if (c.generated()) sb.append(" GENERATED BY DEFAULT AS IDENTITY");
        else if (!c.nullable()) sb.append(" NOT NULL");
        if (c.defaultExpr() != null) sb.append(" DEFAULT ").append(c.defaultExpr());
        return sb.toString();
    }

    private static String uq(String table, String column) { return "uq_" + table + "_" + column; }

    private static String renameConstraint(String table, String from, String to) {
        return "ALTER TABLE " + q(table) + " RENAME CONSTRAINT " + q(from) + " TO " + q(to) + ";";
    }

    private static String renameIndex(String from, String to) {
        return "ALTER INDEX " + q(from) + " RENAME TO " + q(to) + ";";
    }

    private static String fkName(String table, String column) { return "fk_" + table + "_" + column; }

    private static String ixName(String table, String column) { return "ix_" + table + "_" + column; }

    private static String q(String identifier) { return "\"" + identifier.replace("\"", "\"\"") + "\""; }
}