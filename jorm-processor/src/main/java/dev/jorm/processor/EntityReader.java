// EntityReader.java  (replace)
package dev.jorm.processor;

import dev.jorm.annotations.*;
import javax.annotation.processing.Messager;
import javax.lang.model.element.*;
import javax.lang.model.type.*;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import java.util.*;

/** Turns annotated classes into the semantic model, reporting errors on the exact field. */
final class EntityReader {
    private static final Map<String, String> SQL_TYPES = Map.ofEntries(
        Map.entry("java.lang.String", "varchar({len})"),
        Map.entry("java.lang.Integer", "integer"),
        Map.entry("java.lang.Long", "bigint"),
        Map.entry("java.lang.Short", "smallint"),
        Map.entry("java.lang.Boolean", "boolean"),
        Map.entry("java.lang.Double", "double precision"),
        Map.entry("java.lang.Float", "real"),
        Map.entry("java.math.BigDecimal", "numeric"),
        Map.entry("java.time.Instant", "timestamptz"),
        Map.entry("java.time.LocalDate", "date"),
        Map.entry("java.time.LocalDateTime", "timestamp"),
        Map.entry("java.util.UUID", "uuid"));

    private final Types types;
    private final Elements elements;
    private final Messager messager;
    private boolean failed;

    EntityReader(Types types, Elements elements, Messager messager) {
        this.types = types;
        this.elements = elements;
        this.messager = messager;
    }

    boolean failed() { return failed; }

    void error(Element at, String message) {
        failed = true;
        messager.printMessage(Diagnostic.Kind.ERROR, "jorm: " + message, at);
    }

    EntityModel read(TypeElement type) {
        String pkg = elements.getPackageOf(type).getQualifiedName().toString();
        if (pkg.isEmpty()) {
            error(type, "@Entity classes must be in a named package");
            return null;
        }

        Table table = type.getAnnotation(Table.class);
        String tableName = (table != null && !table.name().isEmpty())
            ? table.name()
            : Names.snake(type.getSimpleName().toString());

        List<ColumnModel> columns = new ArrayList<>();
        List<RelationModel> relations = new ArrayList<>();
        for (VariableElement f : ElementFilter.fieldsIn(type.getEnclosedElements())) {
            Set<Modifier> mods = f.getModifiers();
            if (mods.contains(Modifier.STATIC) || mods.contains(Modifier.TRANSIENT)) continue;

            if (f.getAnnotation(ManyToOne.class) != null || f.getAnnotation(OneToMany.class) != null) {
                RelationModel r = readRelation(f);
                if (r != null) relations.add(r);
                continue;
            }
            ColumnModel c = readColumn(f);
            if (c != null) columns.add(c);
        }

        long ids = columns.stream().filter(ColumnModel::id).count();
        if (ids != 1) error(type, "an @Entity needs exactly one @Id field (found " + ids + ")");

        RenamedFrom tableRename = type.getAnnotation(RenamedFrom.class);
        String renamedFrom = tableRename == null ? null : tableRename.value();
        if (renamedFrom != null && (renamedFrom.isBlank() || renamedFrom.equals(tableName))) {
            error(type, "@RenamedFrom must name the table's previous name, which differs from the current one");
        }

        List<IndexModel> indexes = new ArrayList<>();
        if (table != null) {
            for (Index ix : table.indexes()) {
                if (ix.fields().length == 0) {
                    error(type, "index '" + ix.name() + "' needs at least one field");
                    continue;
                }
                indexes.add(new IndexModel(ix.name(), List.of(ix.fields()), List.of(), ix.unique(), type));
            }
        }

        return failed ? null : new EntityModel(pkg, type.getSimpleName().toString(),
            type.getQualifiedName().toString(), tableName, columns, relations, renamedFrom, indexes);
    }

    private RelationModel readRelation(VariableElement f) {
        String name = f.getSimpleName().toString();
        if (f.getAnnotation(RenamedFrom.class) != null) {
            error(f, "@RenamedFrom isn't supported on relation fields; keep the old column with @JoinColumn(name = \"...\")");
            return null;
        }
        ManyToOne m2o = f.getAnnotation(ManyToOne.class);
        OneToMany o2m = f.getAnnotation(OneToMany.class);
        if (m2o != null && o2m != null) {
            error(f, "a field can't be both @ManyToOne and @OneToMany");
            return null;
        }

        boolean many = o2m != null;
        TypeElement target = many ? listElementType(f.asType()) : entityType(f.asType());
        if (target == null) {
            error(f, many ? "@OneToMany fields must be declared as List<SomeEntity>"
                          : "@ManyToOne fields must have an @Entity class as their type");
            return null;
        }
        if (target.getAnnotation(Entity.class) == null) {
            error(f, "'" + target.getSimpleName() + "' is not an @Entity");
            return null;
        }

        String qualified = target.getQualifiedName().toString();
        String targetPkg = elements.getPackageOf(target).getQualifiedName().toString();
        String targetName = target.getSimpleName().toString();
        JoinColumn jc = f.getAnnotation(JoinColumn.class);

        if (many) {
            if (jc != null) {
                error(f, "@JoinColumn belongs on the @ManyToOne side, not on a @OneToMany field");
                return null;
            }
            return new RelationModel(name, true, qualified, targetPkg, targetName,
                false, null, null, o2m.mappedBy(), null, null, null, f);
        }

        boolean nullable = f.getAnnotation(Nullable.class) != null;
        OnDelete action = m2o.onDelete();
        if (action == OnDelete.SET_NULL && !nullable) {
            error(f, "onDelete = SET_NULL needs the relation to be @Nullable");
            return null;
        }
        String joinColumn = (jc != null && !jc.name().isEmpty()) ? jc.name() : null;
        return new RelationModel(name, false, qualified, targetPkg, targetName,
            nullable, action.sql(), joinColumn, null, null, null, null, f);
    }

    /** The class behind a plain declared type, or null. */
    private TypeElement entityType(TypeMirror t) {
        if (t.getKind() != TypeKind.DECLARED) return null;
        Element e = ((DeclaredType) t).asElement();
        return e instanceof TypeElement te ? te : null;
    }

    /** The class inside List<X>, or null if the type isn't a List with one type argument. */
    private TypeElement listElementType(TypeMirror t) {
        if (t.getKind() != TypeKind.DECLARED) return null;
        DeclaredType d = (DeclaredType) t;
        if (!((TypeElement) d.asElement()).getQualifiedName().contentEquals("java.util.List")) return null;
        if (d.getTypeArguments().size() != 1) return null;
        return entityType(d.getTypeArguments().get(0));
    }

    private ColumnModel readColumn(VariableElement f) {
        TypeMirror t = f.asType();
        String javaType = javaTypeOf(t);
        String sqlBase = javaType == null ? null : SQL_TYPES.get(javaType);
        if (sqlBase == null && isEnum(t)) sqlBase = "varchar({len})";   // enums are stored as their name()
        if (sqlBase == null) {
            error(f, "unsupported field type '" + t + "' (relations need @ManyToOne or @OneToMany; "
                + "collections and enums arrive in later steps)");
            return null;
        }

        String name = f.getSimpleName().toString();
        Column col = f.getAnnotation(Column.class);
        String column = (col != null && !col.name().isEmpty()) ? col.name() : Names.snake(name);
        String sqlType = sqlBase.replace("{len}", String.valueOf(col != null ? col.length() : 255));

        if (f.getAnnotation(Text.class) != null) {
            if (!javaType.equals("java.lang.String")) {
                error(f, "@Text can only be used on a String field");
                return null;
            }
            sqlType = "text";
        }

        boolean primitive = t.getKind().isPrimitive();
        boolean id = f.getAnnotation(Id.class) != null;
        boolean generated = f.getAnnotation(GeneratedValue.class) != null;
        boolean nullable = f.getAnnotation(Nullable.class) != null && !primitive;
        Default def = f.getAnnotation(Default.class);

        if (generated && !(id && (javaType.equals("java.lang.Integer") || javaType.equals("java.lang.Long")))) {
            error(f, "@GeneratedValue is only supported on an @Id of type Integer or Long");
            return null;
        }
        if (id && nullable) {
            error(f, "@Id fields cannot be @Nullable");
            return null;
        }

        RenamedFrom rename = f.getAnnotation(RenamedFrom.class);
        String renamedFrom = rename == null ? null : rename.value();
        if (renamedFrom != null && (renamedFrom.isBlank() || renamedFrom.equals(column))) {
            error(f, "@RenamedFrom must name the column's previous name, which differs from the current one ('"
                + column + "')");
            return null;
        }

        UpdatedAt stamp = f.getAnnotation(UpdatedAt.class);
        boolean updatedAt = stamp != null;
        if (updatedAt && !(javaType.equals("java.time.Instant") || javaType.equals("java.time.LocalDateTime"))) {
            error(f, "@UpdatedAt needs an Instant or LocalDateTime field");
            return null;
        }
        if (updatedAt && nullable) {
            error(f, "@UpdatedAt fields cannot be @Nullable");
            return null;
        }
        String defaultExpr = def != null ? def.value() : (updatedAt ? "now()" : null);

        return new ColumnModel(name, column, javaType, sqlType, nullable, id, generated,
            f.getAnnotation(Unique.class) != null, defaultExpr, renamedFrom, updatedAt);
    }

    /** Fully qualified, boxed type name, or null for anything with type arguments. */
    private String javaTypeOf(TypeMirror t) {
        if (t.getKind().isPrimitive()) {
            return types.boxedClass((PrimitiveType) t).getQualifiedName().toString();
        }
        if (t.getKind() == TypeKind.DECLARED) {
            DeclaredType d = (DeclaredType) t;
            if (!d.getTypeArguments().isEmpty()) return null;
            return ((TypeElement) d.asElement()).getQualifiedName().toString();
        }
        return null;
    }

    private boolean isEnum(TypeMirror t) {
        return t.getKind() == TypeKind.DECLARED
            && ((DeclaredType) t).asElement().getKind() == ElementKind.ENUM;
    }
}