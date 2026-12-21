// Snapshot.java  (replace)
package dev.jorm.schema;

import java.util.*;

/** Schema <-> deterministic JSON. Version 2 adds foreign keys; version 1 files still load (no FKs). */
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
                    cols.add(cm);
                }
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
                tm.put("columns", cols);
                tm.put("foreignKeys", fks);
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
                    (Boolean) cm.get("unique"), (String) cm.get("default")));
            }
            List<ForeignKeyDef> fks = new ArrayList<>();
            Object rawFks = tm.get("foreignKeys");          // absent in version 1 snapshots
            if (rawFks != null) {
                for (Object fo : (List<Object>) rawFks) {
                    Map<String, Object> fm = (Map<String, Object>) fo;
                    fks.add(new ForeignKeyDef((String) fm.get("column"), (String) fm.get("refTable"),
                        (String) fm.get("refColumn"), (String) fm.get("onDelete")));
                }
            }
            tables.add(new TableDef((String) tm.get("name"), cols, (String) tm.get("primaryKey"), fks));
        }
        return new Schema(tables);
    }
}