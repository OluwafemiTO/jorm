// Differ.java  (replace)
package dev.jorm.schema;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Compares two schemas and returns the operations that turn `from` into `to`, in a safe order:
 * renames, drop FKs, create tables, alter columns, add FKs, drop columns, drop tables.
 */
public final class Differ {
    private Differ() {}

    /** A table in the new schema paired with its old self (old is null for brand-new tables). */
    private record Match(TableDef old, TableDef now, Map<String, String> columnRenames) {}   // old column -> new column

    public static List<Op> diff(Schema from, Schema to) {
        Map<String, TableDef> before = byName(from);
        Map<String, TableDef> after = byName(to);

        // 1. pair each new table with its old self, following @RenamedFrom
        List<Match> matches = new ArrayList<>();
        Map<String, Match> byOld = new HashMap<>();
        Set<String> renameSources = new HashSet<>();
        for (TableDef now : after.values()) {
            TableDef old = before.get(now.name());
            String hint = now.renamedFrom();
            if (old == null && hint != null && before.containsKey(hint) && !after.containsKey(hint)) {
                if (!renameSources.add(hint)) {
                    throw new IllegalStateException("More than one table claims to be renamed from '" + hint + "'");
                }
                old = before.get(hint);
            }
            Match m = new Match(old, now, old == null ? Map.of() : columnRenames(old, now));
            matches.add(m);
            if (old != null) byOld.put(old.name(), m);
        }

        List<Op> renameTables = new ArrayList<>();
        List<Op> renameColumns = new ArrayList<>();
        List<Op> dropFks = new ArrayList<>();
        List<Op> creates = new ArrayList<>();
        List<Op> alters = new ArrayList<>();
        List<Op> addFks = new ArrayList<>();
        List<Op> dropColumns = new ArrayList<>();
        List<Op> dropTables = new ArrayList<>();
        List<Op> dropIndexes = new ArrayList<>();
        List<Op> addIndexes = new ArrayList<>();

        // 2. renames first, so every later statement can use the new names
        for (Match m : matches) {
            TableDef old = m.old();
            if (old == null) continue;
            if (!old.name().equals(m.now().name())) {
                renameTables.add(new Op.RenameTable(old.name(), m.now().name(),
                    old.columns().stream().filter(ColumnDef::unique).map(ColumnDef::name).toList(),
                    old.foreignKeys().stream().map(ForeignKeyDef::column).toList()));
            }
            Set<String> fkColumns = old.foreignKeys().stream()
                .map(ForeignKeyDef::column).collect(Collectors.toSet());
            Map<String, ColumnDef> oldColumns = columns(old);
            m.columnRenames().forEach((oldName, newName) -> renameColumns.add(new Op.RenameColumn(
                m.now().name(), oldName, newName, oldColumns.get(oldName).unique(), fkColumns.contains(oldName))));
        }

        // 3. a foreign key goes if it changed, vanished, or its table or target table is being dropped
        for (TableDef t : before.values()) {
            Match m = byOld.get(t.name());
            for (ForeignKeyDef fk : t.foreignKeys()) {
                boolean keep = m != null && m.now().foreignKeys().contains(translate(byOld, t.name(), fk));
                if (!keep) {
                    String table = m == null ? t.name() : m.now().name();
                    String column = m == null ? fk.column() : renamedColumn(byOld, t.name(), fk.column());
                    dropFks.add(new Op.DropForeignKey(table, column));
                }
            }
        }

        // indexes that changed or vanished, compared through the renames like foreign keys
        for (TableDef t : before.values()) {
            Match m = byOld.get(t.name());
            if (m == null) continue;   // the whole table is going away
            for (IndexDef ix : t.indexes()) {
                if (!m.now().indexes().contains(translate(byOld, t.name(), ix))) {
                    dropIndexes.add(new Op.DropIndex(m.now().name(), ix.name(), ix.unique()));
                }
            }
        }

        // 4. tables and columns
        for (Match m : matches) {
            if (m.old() == null) creates.add(new Op.CreateTable(m.now()));
            else diffColumns(m, alters, dropColumns);
        }
        for (TableDef t : before.values()) {
            if (!byOld.containsKey(t.name())) dropTables.add(new Op.DropTable(t.name()));
        }

        // 5. foreign keys that are new or changed
        for (Match m : matches) {
            Set<ForeignKeyDef> existing = new HashSet<>();
            if (m.old() != null) {
                for (ForeignKeyDef fk : m.old().foreignKeys()) {
                    existing.add(translate(byOld, m.old().name(), fk));
                }
            }
            for (ForeignKeyDef fk : m.now().foreignKeys()) {
                if (!existing.contains(fk)) addFks.add(new Op.AddForeignKey(m.now().name(), fk));
            }

            Set<IndexDef> existingIndexes = new HashSet<>();
            if (m.old() != null) {
                for (IndexDef ix : m.old().indexes()) existingIndexes.add(translate(byOld, m.old().name(), ix));
            }
            for (IndexDef ix : m.now().indexes()) {
                if (!existingIndexes.contains(ix)) addIndexes.add(new Op.AddIndex(m.now().name(), ix));
            }
        }

        List<Op> ops = new ArrayList<>();
        ops.addAll(renameTables);
        ops.addAll(renameColumns);
        ops.addAll(dropFks);
        ops.addAll(dropIndexes);
        ops.addAll(creates);
        ops.addAll(alters);
        ops.addAll(addFks);
        ops.addAll(addIndexes);
        ops.addAll(dropColumns);
        ops.addAll(dropTables);
        return ops;
    }

    private static IndexDef translate(Map<String, Match> byOld, String ownerTable, IndexDef ix) {
        return new IndexDef(ix.name(),
            ix.columns().stream().map(c -> renamedColumn(byOld, ownerTable, c)).toList(),
            ix.unique());
    }

    /** Valid column renames of one table: old column name to new column name. */
    private static Map<String, String> columnRenames(TableDef old, TableDef now) {
        Map<String, ColumnDef> before = columns(old);
        Map<String, ColumnDef> after = columns(now);
        Map<String, String> renames = new LinkedHashMap<>();
        Set<String> sources = new HashSet<>();
        for (ColumnDef c : now.columns()) {
            String hint = c.renamedFrom();
            if (hint != null && !before.containsKey(c.name()) && before.containsKey(hint) && !after.containsKey(hint)) {
                if (!sources.add(hint)) {
                    throw new IllegalStateException("More than one column of '" + now.name()
                        + "' claims to be renamed from '" + hint + "'");
                }
                renames.put(hint, c.name());
            }
        }
        return renames;
    }

    private static void diffColumns(Match m, List<Op> alters, List<Op> drops) {
        TableDef old = m.old();
        TableDef now = m.now();
        String table = now.name();

        String oldPk = m.columnRenames().getOrDefault(old.primaryKey(), old.primaryKey());
        if (!oldPk.equals(now.primaryKey())) {
            throw new IllegalStateException("Changing the primary key of '" + table + "' is not supported yet");
        }

        Map<String, ColumnDef> before = columns(old);
        Set<String> matchedOld = new HashSet<>();

        for (ColumnDef c : now.columns()) {
            ColumnDef o = before.get(c.name());
            if (o == null) {
                for (Map.Entry<String, String> r : m.columnRenames().entrySet()) {
                    if (r.getValue().equals(c.name())) o = before.get(r.getKey());
                }
            }
            if (o == null) { alters.add(new Op.AddColumn(table, c)); continue; }
            matchedOld.add(o.name());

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
            if (!matchedOld.contains(c.name())) drops.add(new Op.DropColumn(table, c.name()));
        }
    }

    private static String renamedTable(Map<String, Match> byOld, String oldTable) {
        Match m = byOld.get(oldTable);
        return m == null ? oldTable : m.now().name();
    }

    private static String renamedColumn(Map<String, Match> byOld, String oldTable, String oldColumn) {
        Match m = byOld.get(oldTable);
        return m == null ? oldColumn : m.columnRenames().getOrDefault(oldColumn, oldColumn);
    }

    /** An old foreign key written with the names its tables and columns have after the renames. */
    private static ForeignKeyDef translate(Map<String, Match> byOld, String ownerTable, ForeignKeyDef fk) {
        return new ForeignKeyDef(
            renamedColumn(byOld, ownerTable, fk.column()),
            renamedTable(byOld, fk.refTable()),
            renamedColumn(byOld, fk.refTable(), fk.refColumn()),
            fk.onDelete());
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