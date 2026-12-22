// Snapshot.java  (replace)
package dev.jorm.schema;

import java.util.*;

/**
 * Schema <-> deterministic JSON. Optional keys (foreignKeys, renamedFrom) are only written when present,
 * so older snapshots load unchanged and stay byte-identical.
 */
public final class Snapshot {
    public static final int VERSION = 2;
    private Snapshot() {}

    public static String toJson(Schema schema) {
        List<Object> tables = new ArrayList<>();
        schema.tables().stream()
            .sorted(Comparator.comparing(TableDef::name))
            .forEach(t -> {
                List<Object> cols = new ArrayList<>();
                for (ColumnDef c : t.columns()) {
                    Map<String, Object> cm = new LinkedHashMap<>();
                    cm.put("name", c.name());
                    cm.put("type", c.type());
                    cm.put("nullable", c.nullable());
                    cm.put("generated", c.generated());
                    cm.put("unique", c.unique());
                    cm.put("default", c.defaultExpr());
                    if (c.renamedFrom() != null) cm.put("renamedFrom", c.renamedFrom());
                    cols.add(cm);
                }
                List<Object> indexes = new ArrayList<>();
                t.indexes().stream()
                    .sorted(Comparator.comparing(IndexDef::name))
                    .forEach(ix -> {
                        Map<String, Object> im = new LinkedHashMap<>();
                        im.put("name", ix.name());
                        im.put("columns", new ArrayList<Object>(ix.columns()));
                        im.put("unique", ix.unique());
                        indexes.add(im);
                    });
                List<Object> fks = new ArrayList<>();
                t.foreignKeys().stream()
                    .sorted(Comparator.comparing(ForeignKeyDef::column))
                    .forEach(fk -> {
                        Map<String, Object> fm = new LinkedHashMap<>();
                        fm.put("column", fk.column());
                        fm.put("refTable", fk.refTable());
                        fm.put("refColumn", fk.refColumn());
                        fm.put("onDelete", fk.onDelete());
                        fks.add(fm);
                    });

                Map<String, Object> tm = new LinkedHashMap<>();
                tm.put("name", t.name());
                tm.put("primaryKey", t.primaryKey());
                if (t.renamedFrom() != null) tm.put("renamedFrom", t.renamedFrom());
                tm.put("columns", cols);
                tm.put("foreignKeys", fks);
                if (!indexes.isEmpty()) tm.put("indexes", indexes);
                tables.add(tm);
            });

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", VERSION);
        root.put("tables", tables);
        return Json.write(root);
    }

    @SuppressWarnings("unchecked")
    public static Schema fromJson(String json) {
        Map<String, Object> root = (Map<String, Object>) Json.parse(json);
        Object version = root.get("version");
        if (!(version instanceof Number n) || n.intValue() < 1 || n.intValue() > VERSION) {
            throw new IllegalArgumentException("Unsupported snapshot version: " + version);
        }
        List<TableDef> tables = new ArrayList<>();
        for (Object to : (List<Object>) root.get("tables")) {
            Map<String, Object> tm = (Map<String, Object>) to;
            List<ColumnDef> cols = new ArrayList<>();
            for (Object co : (List<Object>) tm.get("columns")) {
                Map<String, Object> cm = (Map<String, Object>) co;
                cols.add(new ColumnDef(
                    (String) cm.get("name"), (String) cm.get("type"),
                    (Boolean) cm.get("nullable"), (Boolean) cm.get("generated"),
                    (Boolean) cm.get("unique"), (String) cm.get("default"),
                    (String) cm.get("renamedFrom")));
            }
            List<ForeignKeyDef> fks = new ArrayList<>();
            Object rawFks = tm.get("foreignKeys");
            if (rawFks != null) {
                for (Object fo : (List<Object>) rawFks) {
                    Map<String, Object> fm = (Map<String, Object>) fo;
                    fks.add(new ForeignKeyDef((String) fm.get("column"), (String) fm.get("refTable"),
                        (String) fm.get("refColumn"), (String) fm.get("onDelete")));
                }
            }
            List<IndexDef> indexes = new ArrayList<>();
            Object rawIndexes = tm.get("indexes");
            if (rawIndexes != null) {
                for (Object io : (List<Object>) rawIndexes) {
                    Map<String, Object> im = (Map<String, Object>) io;
                    List<String> columns = new ArrayList<>();
                    for (Object c : (List<Object>) im.get("columns")) columns.add((String) c);
                    indexes.add(new IndexDef((String) im.get("name"), columns, (Boolean) im.get("unique")));
                }
            }
            tables.add(new TableDef((String) tm.get("name"), cols, (String) tm.get("primaryKey"), fks,
                (String) tm.get("renamedFrom"), indexes));
        }
        return new Schema(tables);
    }
}