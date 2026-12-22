// SchemaBuilder.java  (replace)
package dev.jorm.processor;

import dev.jorm.schema.ColumnDef;
import dev.jorm.schema.ForeignKeyDef;
import dev.jorm.schema.Schema;
import dev.jorm.schema.TableDef;
import dev.jorm.schema.IndexDef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Converts the processor's entity models into the shared schema model. */
final class SchemaBuilder {
    private SchemaBuilder() {}

    static Schema build(List<EntityModel> models) {
        Map<String, EntityModel> byName = new HashMap<>();
        for (EntityModel m : models) byName.put(m.qualified(), m);

        List<TableDef> tables = new ArrayList<>();
        for (EntityModel e : models) {
            List<ColumnDef> cols = new ArrayList<>();
            String primaryKey = null;
            for (ColumnModel c : e.columns()) {
                cols.add(new ColumnDef(c.column(), c.sqlType(), c.nullable(),
                    c.id() && c.generated(), c.unique(), c.defaultExpr(), c.renamedFrom()));
                if (c.id()) primaryKey = c.column();
            }

            List<ForeignKeyDef> fks = new ArrayList<>();
            for (RelationModel r : e.relations()) {
                if (r.many()) continue;
                EntityModel target = byName.get(r.targetQualified());
                ColumnModel fkColumn = e.columns().stream()
                    .filter(c -> c.field().equals(r.fkField())).findFirst().orElseThrow();
                ColumnModel targetPk = target.columns().stream()
                    .filter(ColumnModel::id).findFirst().orElseThrow();
                fks.add(new ForeignKeyDef(fkColumn.column(), target.table(), targetPk.column(), r.onDelete()));
            }
            List<IndexDef> indexes = new ArrayList<>();
            for (IndexModel ix : e.indexes()) indexes.add(new IndexDef(ix.name(), ix.columns(), ix.unique()));
            tables.add(new TableDef(e.table(), cols, primaryKey, fks, e.renamedFrom(), indexes));
        }
        return new Schema(tables);
    }
}