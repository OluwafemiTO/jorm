// Differ.java  (replace)
package dev.jorm.schema;

import java.util.*;

/**
 * Compares two schemas and returns the operations that turn `from` into `to`, in a safe order:
 * drop FKs, create tables, alter columns, add FKs, drop columns, drop tables.
 */
public final class Differ {
    private Differ() {}

    public static List<Op> diff(Schema from, Schema to) {
        Map<String, TableDef> before = byName(from);
        Map<String, TableDef> after = byName(to);

        List<Op> dropFks = new ArrayList<>();
        List<Op> creates = new ArrayList<>();
        List<Op> alters = new ArrayList<>();
        List<Op> addFks = new ArrayList<>();
        List<Op> dropColumns = new ArrayList<>();
        List<Op> dropTables = new ArrayList<>();

        // A foreign key goes if it changed, vanished, or its table or target table is being dropped.
        for (TableDef t : before.values()) {
            TableDef now = after.get(t.name());
            for (ForeignKeyDef fk : t.foreignKeys()) {
                boolean keep = now != null
                    && after.containsKey(fk.refTable())
                    && now.foreignKeys().contains(fk);
                if (!keep) dropFks.add(new Op.DropForeignKey(t.name(), fk.column()));
            }
        }

        for (TableDef t : after.values()) {
            TableDef old = before.get(t.name());
            if (old == null) creates.add(new Op.CreateTable(t));
            else diffColumns(old, t, alters, dropColumns);

            for (ForeignKeyDef fk : t.foreignKeys()) {
                if (old == null || !old.foreignKeys().contains(fk)) {
                    addFks.add(new Op.AddForeignKey(t.name(), fk));
                }
            }
        }

        for (TableDef t : before.values()) {
            if (!after.containsKey(t.name())) dropTables.add(new Op.DropTable(t.name()));
        }

        List<Op> ops = new ArrayList<>();
        ops.addAll(dropFks);
        ops.addAll(creates);
        ops.addAll(alters);
        ops.addAll(addFks);
        ops.addAll(dropColumns);
        ops.addAll(dropTables);
        return ops;
    }

    private static void diffColumns(TableDef old, TableDef now, List<Op> alters, List<Op> drops) {
        String table = now.name();
        if (!old.primaryKey().equals(now.primaryKey())) {
            throw new IllegalStateException("Changing the primary key of '" + table + "' is not supported yet");
        }
        Map<String, ColumnDef> before = columns(old);
        Map<String, ColumnDef> after = columns(now);

        for (ColumnDef c : now.columns()) {
            ColumnDef o = before.get(c.name());
            if (o == null) { alters.add(new Op.AddColumn(table, c)); continue; }

            if (o.generated() != c.generated()) {
                throw new IllegalStateException("Changing @GeneratedValue on '" + table + "." + c.name()
                    + "' is not supported yet");
            }
            if (!o.type().equals(c.type())) alters.add(new Op.AlterType(table, c.name(), c.type()));
            if (o.nullable() != c.nullable()) alters.add(new Op.SetNullable(table, c.name(), c.nullable()));
            if (!Objects.equals(o.defaultExpr(), c.defaultExpr())) {
                alters.add(new Op.SetDefault(table, c.name(), c.defaultExpr()));
            }
            if (o.unique() != c.unique()) {
                alters.add(c.unique() ? new Op.AddUnique(table, c.name()) : new Op.DropUnique(table, c.name()));
            }
        }
        for (ColumnDef c : old.columns()) {
            if (!after.containsKey(c.name())) drops.add(new Op.DropColumn(table, c.name()));
        }
    }

    private static Map<String, TableDef> byName(Schema s) {
        Map<String, TableDef> m = new LinkedHashMap<>();
        s.tables().stream().sorted(Comparator.comparing(TableDef::name)).forEach(t -> m.put(t.name(), t));
        return m;
    }

    private static Map<String, ColumnDef> columns(TableDef t) {
        Map<String, ColumnDef> m = new LinkedHashMap<>();
        for (ColumnDef c : t.columns()) m.put(c.name(), c);
        return m;
    }
}