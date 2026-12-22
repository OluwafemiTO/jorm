// RelationResolver.java
package dev.jorm.processor;

import java.util.*;

/** Second pass: links the two sides of each relation and adds the generated foreign key columns. */
final class RelationResolver {
    private RelationResolver() {}

    static List<EntityModel> resolve(List<EntityModel> models, EntityReader reader) {
        Set<String> indexNames = new HashSet<>();
        Map<String, EntityModel> byName = new HashMap<>();
        for (EntityModel m : models) byName.put(m.qualified(), m);

        List<EntityModel> out = new ArrayList<>();
        for (EntityModel e : models) {
            List<ColumnModel> columns = new ArrayList<>(e.columns());
            List<RelationModel> relations = new ArrayList<>();
            ColumnModel ownPk = pk(e);

            for (RelationModel r : e.relations()) {
                EntityModel target = byName.get(r.targetQualified());
                if (target == null) {
                    reader.error(r.element(), "'" + r.targetQualified() + "' must be an @Entity in the same module");
                    continue;
                }
                ColumnModel targetPk = pk(target);
                if (ownPk == null || targetPk == null) continue;   // the reader already reported the missing @Id

                if (r.many()) {
                    RelationModel back = target.relations().stream()
                        .filter(x -> !x.many() && x.field().equals(r.mappedBy())
                                     && x.targetQualified().equals(e.qualified()))
                        .findFirst().orElse(null);
                    if (back == null) {
                        reader.error(r.element(), "mappedBy = \"" + r.mappedBy() + "\" must name a @ManyToOne field in "
                            + target.name() + " that points back to " + e.name());
                        continue;
                    }
                    relations.add(r.resolved(fkField(back.field(), ownPk), ownPk.field(), ownPk.javaType()));
                } else {
                    String fkField = fkField(r.field(), targetPk);
                    String fkColumn = r.joinColumn() != null
                        ? r.joinColumn()
                        : Names.snake(r.field()) + "_" + targetPk.column();
                    boolean clash = columns.stream()
                        .anyMatch(c -> c.field().equals(fkField) || c.column().equals(fkColumn));
                    if (clash) {
                        reader.error(r.element(), "the foreign key generated for '" + r.field() + "' (field "
                            + fkField + ", column " + fkColumn + ") collides with an existing field; "
                            + "remove that field or use @JoinColumn");
                        continue;
                    }
                    columns.add(new ColumnModel(fkField, fkColumn, targetPk.javaType(), targetPk.sqlType(),
                        r.nullable(), false, false, false, null, null, false));
                    relations.add(r.resolved(fkField, targetPk.field(), targetPk.javaType()));
                }
            }

            List<IndexModel> indexes = new ArrayList<>();
            for (IndexModel ix : e.indexes()) {
                List<String> cols = new ArrayList<>();
                for (String field : ix.fields()) {
                    String column = columnOf(columns, relations, field);
                    if (column == null) {
                        reader.error(ix.element(), "index '" + ix.name() + "': '" + field
                            + "' is not a column or @ManyToOne field of " + e.name());
                    } else {
                        cols.add(column);
                    }
                }
                if (!indexNames.add(ix.name())) {
                    reader.error(ix.element(), "index name '" + ix.name() + "' is used more than once; "
                        + "index names must be unique in the schema");
                }
                indexes.add(new IndexModel(ix.name(), ix.fields(), cols, ix.unique(), ix.element()));
            }

            out.add(new EntityModel(e.pkg(), e.name(), e.qualified(), e.table(), columns, relations, e.renamedFrom(), indexes));
        }
        return out;
    }

    private static ColumnModel pk(EntityModel e) {
        return e.columns().stream().filter(ColumnModel::id).findFirst().orElse(null);
    }

    /** A scalar field's column, or a @ManyToOne field's foreign key column. */
    private static String columnOf(List<ColumnModel> columns, List<RelationModel> relations, String field) {
        for (ColumnModel c : columns) if (c.field().equals(field)) return c.column();
        for (RelationModel r : relations) {
            if (!r.many() && r.field().equals(field)) {
                for (ColumnModel c : columns) if (c.field().equals(r.fkField())) return c.column();
            }
        }
        return null;
    }

    /** e.g. relation "author" + key field "id" gives "authorId". */
    private static String fkField(String relationField, ColumnModel key) {
        return relationField + Character.toUpperCase(key.field().charAt(0)) + key.field().substring(1);
    }
}