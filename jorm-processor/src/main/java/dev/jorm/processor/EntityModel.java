// EntityModel.java  (replace)
package dev.jorm.processor;
import java.util.List;

record EntityModel(String pkg, String name, String qualified, String table, List<ColumnModel> columns,
                   List<RelationModel> relations, String renamedFrom, List<IndexModel> indexes) {}