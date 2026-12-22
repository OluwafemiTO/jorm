// TableDef.java  (replace)
package dev.jorm.schema;
import java.util.List;

public record TableDef(String name, List<ColumnDef> columns, String primaryKey,
                       List<ForeignKeyDef> foreignKeys, String renamedFrom, List<IndexDef> indexes) {}