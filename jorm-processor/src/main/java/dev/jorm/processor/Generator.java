package dev.jorm.processor;

import java.util.List;

import static java.util.stream.Collectors.joining;

import java.util.ArrayList;

/** Emits Java source as plain strings. */
final class Generator {
    private static final String RT = "dev.jorm.runtime.";

    private Generator() {}

    // ---------- UserRecord ----------
    static String record(EntityModel e) {
        List<String> names = new ArrayList<>();
        List<String> comps = new ArrayList<>();
        for (ColumnModel c : e.columns()) {
            comps.add("    " + (c.nullable() ? "@dev.jorm.annotations.Nullable " : "")
                      + c.javaType() + " " + c.field());
            names.add(c.field());
        }
        for (RelationModel r : e.relations()) {
            comps.add("    @dev.jorm.annotations.Nullable " + relType(r) + " " + r.field());   // null = not loaded
            names.add(r.field());
        }

        String withers = e.relations().stream().map(r -> {
            String args = names.stream().map(n -> n.equals(r.field()) ? "relValue" : n).collect(joining(", "));
            return "    public " + e.name() + "Record with" + cap(r.field()) + "(" + relType(r) + " relValue) {\n"
                 + "        return new " + e.name() + "Record(" + args + ");\n"
                 + "    }";
        }).collect(joining("\n\n"));

        return "package " + e.pkg() + ";\n\n"
             + "public record " + e.name() + "Record(\n" + String.join(",\n", comps) + "\n) {"
             + (withers.isEmpty() ? "" : "\n" + withers + "\n") + "}\n";
    }

    private static String relType(RelationModel r) {
        String rec = r.targetPkg() + "." + r.targetName() + "Record";
        return r.many() ? "java.util.List<" + rec + ">" : rec;
    }

    private static String cap(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    // ---------- UserCreateInput ----------
    static String createInput(EntityModel e) {
        List<ColumnModel> in = e.columns().stream().filter(ColumnModel::inCreateInput).toList();
        List<ColumnModel> req = in.stream().filter(ColumnModel::requiredOnCreate).toList();

        String fields = in.stream()
            .map(c -> "    private final " + c.javaType() + " " + c.field() + ";")
            .collect(joining("\n"));
        String ctorAssign = in.stream()
            .map(c -> "        this." + c.field() + " = b." + c.field() + ";")
            .collect(joining("\n"));
        String getters = in.stream()
            .map(c -> "    public " + c.javaType() + " " + c.field() + "() { return " + c.field() + "; }")
            .collect(joining("\n"));
        String builderFields = in.stream()
            .map(c -> "        private " + (req.contains(c) ? "final " : "") + c.javaType() + " " + c.field() + ";")
            .collect(joining("\n"));
        String reqParams = req.stream().map(c -> c.javaType() + " " + c.field()).collect(joining(", "));
        String reqArgs = req.stream().map(ColumnModel::field).collect(joining(", "));
        String reqAssign = req.stream()
            .map(c -> "            this." + c.field() + " = java.util.Objects.requireNonNull("
                      + c.field() + ", \"" + c.field() + "\");")
            .collect(joining("\n"));
        String setters = in.stream().filter(c -> !req.contains(c))
            .map(c -> "        public Builder " + c.field() + "(" + c.javaType() + " v) { this."
                      + c.field() + " = v; return this; }")
            .collect(joining("\n"));

        return """
            package %1$s;

            public final class %2$sCreateInput {
            %3$s

                private %2$sCreateInput(Builder b) {
            %4$s
                }

            %5$s

                public static Builder builder(%6$s) { return new Builder(%7$s); }

                public static final class Builder {
            %8$s

                    private Builder(%6$s) {
            %9$s
                    }

            %10$s

                    public %2$sCreateInput build() { return new %2$sCreateInput(this); }
                }
            }
            """.formatted(e.pkg(), e.name(), fields, ctorAssign, getters,
                          reqParams, reqArgs, builderFields, reqAssign, setters);
    }

    // ---------- UserUpdateInput ----------
    /** Records only the setters that were called. A nullable column may be set to null; others may not. */
    static String updateInput(EntityModel e) {
        String setters = e.columns().stream()
            .filter(c -> !c.id() && !c.updatedAt())   // primary keys are never updated
            .map(c -> {
                String value = c.nullable()
                    ? "v"
                    : "java.util.Objects.requireNonNull(v, \"" + c.field() + " cannot be set to null\")";
                return "    public " + e.name() + "UpdateInput " + c.field() + "(" + c.javaType()
                     + " v) { changes.put(\"" + c.column() + "\", " + value + "); return this; }";
            })
            .collect(joining("\n"));

        String counters = e.columns().stream()
            .filter(c -> !c.id() && !c.updatedAt() && !c.nullable() && isNumeric(c.javaType()))
            .map(c -> {
                String n = cap(c.field());
                return "    public " + e.name() + "UpdateInput increment" + n + "(" + c.javaType() + " by) {\n"
                     + "        changes.put(\"" + c.column() + "\", new dev.jorm.runtime.Increment("
                     + "java.util.Objects.requireNonNull(by)));\n"
                     + "        return this;\n"
                     + "    }\n"
                     + "    public " + e.name() + "UpdateInput decrement" + n + "(" + c.javaType() + " by) {\n"
                     + "        changes.put(\"" + c.column() + "\", new dev.jorm.runtime.Increment(" + negate(c.javaType()) + "));\n"
                     + "        return this;\n"
                     + "    }";
            })
            .collect(joining("\n"));

        return """
            package %1$s;

            public final class %2$sUpdateInput {
                final java.util.Map<String, Object> changes = new java.util.LinkedHashMap<>();

            %3$s
            
            %4$s
            }
            """.formatted(e.pkg(), e.name(), setters, counters);
    }

    // ---------- UserWhere ----------
    static String where(EntityModel e) {
        String parent = e.name() + "Where";
        String accessors = e.columns().stream()
            .map(c -> "    public " + filterType(c, parent) + " " + c.field() + "() { return new "
                      + RT + filterClass(c) + "<>(\"" + c.column() + "\", conds, this); }")
            .collect(joining("\n"));

        return """
            package %1$s;

            public final class %2$sWhere {
                private final java.util.List<dev.jorm.runtime.Cond> conds;

                %2$sWhere(java.util.List<dev.jorm.runtime.Cond> conds) { this.conds = conds; }

                /** Matches rows that satisfy at least one branch. Each branch is its own AND group. */
                @SafeVarargs
                public final %2$sWhere or(java.util.function.Consumer<%2$sWhere>... branches) {
                    java.util.List<java.util.List<dev.jorm.runtime.Cond>> groups = new java.util.ArrayList<>();
                    for (java.util.function.Consumer<%2$sWhere> branch : branches) {
                        java.util.List<dev.jorm.runtime.Cond> inner = new java.util.ArrayList<>();
                        branch.accept(new %2$sWhere(inner));
                        groups.add(inner);
                    }
                    conds.add(dev.jorm.runtime.Cond.or(groups));
                    return this;
                }

                /** Matches rows that do NOT satisfy all the conditions in the branch. */
                public %2$sWhere not(java.util.function.Consumer<%2$sWhere> branch) {
                    java.util.List<dev.jorm.runtime.Cond> inner = new java.util.ArrayList<>();
                    branch.accept(new %2$sWhere(inner));
                    conds.add(dev.jorm.runtime.Cond.not(inner));
                    return this;
                }

            %3$s
            }
            """.formatted(e.pkg(), e.name(), accessors);
    }

    private static String filterClass(ColumnModel c) {
        if (c.enumeration()) return "Filter";   // equality only
        return switch (c.javaType()) {
            case "java.lang.String" -> "StringFilter";
            case "java.lang.Boolean" -> "Filter";   // ranges on booleans make no sense
            default -> "ComparableFilter";
        };
    }

    private static String filterType(ColumnModel c, String parent) {
        String cls = RT + filterClass(c);
        return filterClass(c).equals("StringFilter")
            ? cls + "<" + parent + ">"
            : cls + "<" + c.javaType() + ", " + parent + ">";
    }

    // ---------- UserOrderBy ----------
    static String orderBy(EntityModel e) {
        String keys = e.columns().stream()
            .map(c -> "    public " + RT + "SortKey<" + e.name() + "OrderBy> " + c.field()
                      + "() { return new " + RT + "SortKey<>(\"" + c.column() + "\", sorts, this); }")
            .collect(joining("\n"));

        return """
            package %1$s;

            public final class %2$sOrderBy {
                private final java.util.List<dev.jorm.runtime.Sort> sorts;

                %2$sOrderBy(java.util.List<dev.jorm.runtime.Sort> sorts) { this.sorts = sorts; }

            %3$s
            }
            """.formatted(e.pkg(), e.name(), keys);
    }

    // ---------- UserQuery ----------
    static String query(EntityModel e) {
        return """
            package %1$s;

            import java.util.ArrayList;
            import java.util.List;
            import java.util.function.Consumer;

            public final class %2$sQuery {
                final List<dev.jorm.runtime.Cond> conds = new ArrayList<>();
                final List<dev.jorm.runtime.Sort> sorts = new ArrayList<>();
                final %2$sInclude include = new %2$sInclude();
                final %2$sSelect select = new %2$sSelect();
                Integer take;
                Integer skip;

                public %2$sQuery where(Consumer<%2$sWhere> spec) {
                    spec.accept(new %2$sWhere(conds));
                    return this;
                }

                public %2$sQuery orderBy(Consumer<%2$sOrderBy> spec) {
                    spec.accept(new %2$sOrderBy(sorts));
                    return this;
                }

                public %2$sQuery include(Consumer<%2$sInclude> spec) {
                    spec.accept(include);
                    return this;
                }

                /** Fetch only these columns. Everything not selected comes back null. */
                public %2$sQuery select(Consumer<%2$sSelect> spec) {
                    spec.accept(select);
                    return this;
                }

                public %2$sQuery take(int n) {
                    if (n < 0) throw new IllegalArgumentException("take must be >= 0");
                    this.take = n;
                    return this;
                }

                public %2$sQuery skip(int n) {
                    if (n < 0) throw new IllegalArgumentException("skip must be >= 0");
                    this.skip = n;
                    return this;
                }

                public boolean hasPaging() { return take != null || skip != null; }

                public boolean hasSelect() { return !select.columns.isEmpty(); }
            }
            """.formatted(e.pkg(), e.name());
    }

    // ---------- UserSelect ----------
    static String select(EntityModel e) {
        String methods = e.columns().stream()
            .map(c -> "    public " + e.name() + "Select " + c.field() + "() { columns.add(\""
                      + c.column() + "\"); return this; }")
            .collect(joining("\n"));

        return """
            package %1$s;

            public final class %2$sSelect {
                final java.util.LinkedHashSet<String> columns = new java.util.LinkedHashSet<>();

                %2$sSelect() {}

            %3$s
            }
            """.formatted(e.pkg(), e.name(), methods);
    }

    // ---------- UserInclude ----------
    static String include(EntityModel e) {
        String fields = e.relations().stream()
            .map(r -> "    java.util.function.Consumer<" + queryType(r) + "> " + r.field() + ";")
            .collect(joining("\n"));
        String methods = e.relations().stream()
            .map(r -> "    public " + e.name() + "Include " + r.field() + "() { return " + r.field() + "(q -> {}); }\n"
                    + "    public " + e.name() + "Include " + r.field() + "(java.util.function.Consumer<"
                    + queryType(r) + "> spec) { this." + r.field() + " = spec; return this; }")
            .collect(joining("\n"));

        return """
            package %1$s;

            public final class %2$sInclude {
            %3$s

                %2$sInclude() {}

            %4$s
            }
            """.formatted(e.pkg(), e.name(), fields, methods);
    }

    private static String queryType(RelationModel r) { return r.targetPkg() + "." + r.targetName() + "Query"; }

    // ---------- UserDelegate ----------
    static String delegate(EntityModel e) {
        ColumnModel id = e.columns().stream().filter(ColumnModel::id).findFirst().orElseThrow();

        String inserts = e.columns().stream()
            .filter(ColumnModel::inCreateInput)
            .map(c -> {
                String get = "in." + c.field() + "()";
                String add = "cols.add(\"" + c.column() + "\"); params.add(" + get + ");";
                return c.requiredOnCreate()
                    ? "        " + add
                    : "        if (" + get + " != null) { " + add + " }";
            })
            .collect(joining("\n"));

        List<String> mapParts = new ArrayList<>();
        for (ColumnModel c : e.columns()) {
            mapParts.add("all || selected.contains(\"" + c.column() + "\") ? Jdbc.get(rs, \""
                + c.column() + "\", " + c.javaType() + ".class) : null");
        }
        for (RelationModel r : e.relations()) mapParts.add("null");   // relations are filled in by include
        String mapArgs = String.join(",\n            ", mapParts);

        String finders = e.columns().stream()
            .filter(c -> c.unique() && !c.id())
            .map(c -> {
                String method = "findBy" + cap(c.field());
                return "    public Optional<" + e.name() + "Record> " + method + "(" + c.javaType() + " "
                     + c.field() + ") {\n"
                     + "        return findFirst(q -> q.where(w -> w." + c.field() + "().eq(" + c.field() + ")));\n"
                     + "    }\n";
            })
            .collect(joining("\n"));

        String applies = e.relations().stream()
            .map(r -> "        if (inc." + r.field() + " != null) rows = load" + cap(r.field())
                      + "(rows, inc." + r.field() + ");")
            .collect(joining("\n"));
        String loaders = e.relations().stream().map(r -> loader(e, r)).collect(joining("\n"));
        String touch = e.columns().stream()
            .filter(ColumnModel::updatedAt)
            .map(c -> "        in.changes.put(\"" + c.column() + "\", "
                      + (c.javaType().equals("java.time.Instant") ? "java.time.Instant.now()" : "java.time.LocalDateTime.now()")
                      + ");")
            .collect(joining("\n"));

        String upserts = e.columns().stream()
            .filter(c -> c.inCreateInput() && (c.unique() || c.id()))
            .map(c -> """

                    /** Inserts the row; if one with the same %s already exists, applies onConflict to it instead. */
                    public %sRecord upsertBy%s(%sCreateInput in, Consumer<%sUpdateInput> onConflict) {
                        List<String> cols = new ArrayList<>();
                        List<Object> params = new ArrayList<>();
                %s
                        %sUpdateInput change = new %sUpdateInput();
                        onConflict.accept(change);
                        if (!change.changes.isEmpty()) touch(change);
                        return db.queryOne(Sql.upsert(TABLE, cols, "%s", change.changes, params), params, %sDelegate::map);
                    }
                """.formatted(c.field(), e.name(), cap(c.field()), e.name(), e.name(),
                              inserts, e.name(), e.name(), c.column(), e.name()))
            .collect(joining("\n"));
        String fkSelects = e.relations().stream()
            .filter(r -> !r.many())
            .map(r -> {
                String column = e.columns().stream()
                    .filter(c -> c.field().equals(r.fkField())).findFirst().orElseThrow().column();
                return "        if (q.include." + r.field() + " != null) cols.add(\"" + column + "\");";
            })
            .collect(joining("\n"));

        return """
            package %1$s;

            import dev.jorm.runtime.Cmp;
            import dev.jorm.runtime.Cond;
            import dev.jorm.runtime.Db;
            import dev.jorm.runtime.Jdbc;
            import dev.jorm.runtime.JormException;
            import dev.jorm.runtime.NotFoundException;
            import dev.jorm.runtime.Sort;
            import dev.jorm.runtime.Sql;
            import java.sql.ResultSet;
            import java.sql.SQLException;
            import java.util.ArrayList;
            import java.util.HashMap;
            import java.util.LinkedHashSet;
            import java.util.List;
            import java.util.Map;
            import java.util.Optional;
            import java.util.Set;
            import java.util.function.Consumer;
            import java.util.stream.Collectors;

            public final class %2$sDelegate {
                private static final String TABLE = "%3$s";
                private static final String PK = "%7$s";
                private final Db db;

                public %2$sDelegate(Db db) { this.db = db; }

                // ---------- create ----------

                public %2$sRecord create(%2$sCreateInput in) {
                    List<String> cols = new ArrayList<>();
                    List<Object> params = new ArrayList<>();
            %4$s
                    return db.queryOne(Sql.insertReturning(TABLE, cols), params, %2$sDelegate::map);
                }

                // ---------- read ----------

                public List<%2$sRecord> findMany() { return findMany(q -> {}); }

                public List<%2$sRecord> findMany(Consumer<%2$sQuery> spec) {
                    %2$sQuery q = new %2$sQuery();
                    spec.accept(q);
                    List<Sort> sorts = q.sorts;
                    // paging without an explicit order would be unstable, so fall back to the primary key
                    if (sorts.isEmpty() && (q.take != null || q.skip != null)) {
                        sorts = List.of(new Sort(PK, false));
                    }
                    List<String> columns = selectedColumns(q);
                    List<Object> params = new ArrayList<>();
                    String sql = Sql.select(TABLE, columns, q.conds, sorts, q.take, q.skip, params);
                    return applyIncludes(db.query(sql, params, rs -> mapSelected(rs, columns)), q.include);
                }

                public Optional<%2$sRecord> findFirst(Consumer<%2$sQuery> spec) {
                    return findMany(q -> { spec.accept(q); q.take(1); }).stream().findFirst();
                }

                public Optional<%2$sRecord> findById(%6$s id) {
                    return findById(id, q -> {});
                }

                public Optional<%2$sRecord> findById(%6$s id, Consumer<%2$sQuery> spec) {
                    return findFirst(q -> { q.where(w -> w.%9$s().eq(id)); spec.accept(q); });
                }

            %8$s
                public long count() { return count(w -> {}); }

                public long count(Consumer<%2$sWhere> where) {
                    List<Object> params = new ArrayList<>();
                    return db.<Long>queryOne(Sql.count(TABLE, conds(where), params), params, rs -> rs.getLong(1));
                }

                // ---------- update ----------

                /** Updates one row by primary key. Throws NotFoundException if it doesn't exist. */
                public %2$sRecord update(%6$s id, Consumer<%2$sUpdateInput> data) {
                    %2$sUpdateInput in = new %2$sUpdateInput();
                    data.accept(in);
                    if (in.changes.isEmpty()) return findById(id).orElseThrow(() -> notFound(id));
                    touch(in);

                    List<Object> params = new ArrayList<>();
                    String sql = Sql.update(TABLE, in.changes, List.of(new Cond(PK, Cmp.EQ, id)), true, params);
                    List<%2$sRecord> rows = db.query(sql, params, %2$sDelegate::map);
                    if (rows.isEmpty()) throw notFound(id);
                    return rows.get(0);
                }

                /** Returns the number of rows changed. Needs at least one condition; see updateAll. */
                public int updateMany(Consumer<%2$sWhere> where, Consumer<%2$sUpdateInput> data) {
                    List<Cond> conds = conds(where);
                    if (conds.isEmpty()) {
                        throw new JormException("updateMany needs at least one condition; use updateAll(...) to change every row");
                    }
                    return runUpdate(conds, data);
                }

                public int updateAll(Consumer<%2$sUpdateInput> data) { return runUpdate(List.of(), data); }

                private int runUpdate(List<Cond> conds, Consumer<%2$sUpdateInput> data) {
                    %2$sUpdateInput in = new %2$sUpdateInput();
                    data.accept(in);
                    if (in.changes.isEmpty()) return 0;
                    touch(in);
                    List<Object> params = new ArrayList<>();
                    return db.execute(Sql.update(TABLE, in.changes, conds, false, params), params);
                }

                // ---------- delete ----------

                /** Deletes one row by primary key and returns it. Throws NotFoundException if it doesn't exist. */
                public %2$sRecord delete(%6$s id) {
                    List<Object> params = new ArrayList<>();
                    String sql = Sql.delete(TABLE, List.of(new Cond(PK, Cmp.EQ, id)), true, params);
                    List<%2$sRecord> rows = db.query(sql, params, %2$sDelegate::map);
                    if (rows.isEmpty()) throw notFound(id);
                    return rows.get(0);
                }

                /** Returns the number of rows deleted. Needs at least one condition; see deleteAll. */
                public int deleteMany(Consumer<%2$sWhere> where) {
                    List<Cond> conds = conds(where);
                    if (conds.isEmpty()) {
                        throw new JormException("deleteMany needs at least one condition; use deleteAll() to delete every row");
                    }
                    return runDelete(conds);
                }

                public int deleteAll() { return runDelete(List.of()); }

                private int runDelete(List<Cond> conds) {
                    List<Object> params = new ArrayList<>();
                    return db.execute(Sql.delete(TABLE, conds, false, params), params);
                }
                
                // ---------- batch, upsert, raw SQL ----------

                /** Inserts every row in one transaction and returns them in order. */
                public List<%2$sRecord> createMany(List<%2$sCreateInput> inputs) {
                    return db.transaction(tx -> {
                        %2$sDelegate d = new %2$sDelegate(tx);
                        List<%2$sRecord> out = new ArrayList<>(inputs.size());
                        for (%2$sCreateInput item : inputs) out.add(d.create(item));
                        return out;
                    });
                }
            %14$s

                /** Maps a row of "SELECT * FROM table" to a record, for raw queries via db().query(...). */
                public static %2$sRecord fromRow(ResultSet rs) throws SQLException { return map(rs); }

                private static void touch(%2$sUpdateInput in) {
            %13$s
                }

                // ---------- relations ----------

                private List<%2$sRecord> applyIncludes(List<%2$sRecord> rows, %2$sInclude inc) {
                    if (rows.isEmpty()) return rows;
            %10$s
                    return rows;
                }
            %11$s
                // ---------- helpers ----------

                private static List<Cond> conds(Consumer<%2$sWhere> where) {
                    List<Cond> conds = new ArrayList<>();
                    where.accept(new %2$sWhere(conds));
                    return conds;
                }

                private static NotFoundException notFound(%6$s id) {
                    return new NotFoundException("%2$s with id " + id + " not found");
                }

                private static %2$sRecord map(ResultSet rs) throws SQLException {
                    return mapSelected(rs, List.of());
                }

                /** An empty selection means every column. Unselected components stay null. */
                private static %2$sRecord mapSelected(ResultSet rs, List<String> selected) throws SQLException {
                    boolean all = selected.isEmpty();
                    return new %2$sRecord(
                        %5$s);
                }

                private static List<String> selectedColumns(%2$sQuery q) {
                    if (q.select.columns.isEmpty()) return List.of();
                    java.util.LinkedHashSet<String> cols = new java.util.LinkedHashSet<>(q.select.columns);
                    cols.add(PK);   // the key is always needed to stitch includes
            %12$s
                    return new ArrayList<>(cols);
                }
            }
            """.formatted(e.pkg(), e.name(), e.table(), inserts, mapArgs,
                          id.javaType(), id.column(), finders, id.field(), applies, loaders, fkSelects, touch, upserts);
    }

    /** One batched loader per relation: a single extra query, then stitch the results in memory. */
    private static String loader(EntityModel e, RelationModel r) {
        String self = e.name() + "Record";
        String rec = r.targetPkg() + "." + r.targetName() + "Record";
        String del = r.targetPkg() + "." + r.targetName() + "Delegate";
        String qry = queryType(r);

        if (r.many()) {
            // e.g. User.posts: load all Post rows whose authorId is among the parents' ids
            return """

                    private List<%1$s> load%2$s(List<%1$s> rows, Consumer<%3$s> spec) {
                        List<%4$s> keys = rows.stream().map(%1$s::%5$s).toList();
                        List<%6$s> children = new %7$s(db).findMany(q -> {
                            q.where(w -> w.%8$s().in(keys));
                            spec.accept(q);
                            if (q.hasSelect()) q.select(s -> s.%8$s());   // the FK is needed to group children by parent
                            if (q.hasPaging()) throw new JormException("take/skip are not supported inside include(%9$s)");
                        });
                        Map<%4$s, List<%6$s>> grouped = children.stream().collect(Collectors.groupingBy(%6$s::%8$s));
                        List<%1$s> out = new ArrayList<>(rows.size());
                        for (%1$s r : rows) out.add(r.with%2$s(grouped.getOrDefault(r.%5$s(), List.of())));
                        return out;
                    }
                """.formatted(self, cap(r.field()), qry, r.keyType(), r.keyField(), rec, del, r.fkField(), r.field());
        }
        // e.g. Post.author: load the User rows whose id is among the children's authorId values
        return """

                private List<%1$s> load%2$s(List<%1$s> rows, Consumer<%3$s> spec) {
                    Set<%4$s> keys = new LinkedHashSet<>();
                    for (%1$s r : rows) {
                        if (r.%8$s() != null) keys.add(r.%8$s());
                    }
                    Map<%4$s, %6$s> byKey = new HashMap<>();
                    if (!keys.isEmpty()) {
                        List<%6$s> targets = new %7$s(db).findMany(q -> {
                            q.where(w -> w.%5$s().in(keys));
                            spec.accept(q);
                            if (q.hasPaging()) throw new JormException("take/skip are not supported inside include(%9$s)");
                        });
                        for (%6$s t : targets) byKey.put(t.%5$s(), t);
                    }
                    List<%1$s> out = new ArrayList<>(rows.size());
                    for (%1$s r : rows) out.add(r.with%2$s(r.%8$s() == null ? null : byKey.get(r.%8$s())));
                    return out;
                }
            """.formatted(self, cap(r.field()), qry, r.keyType(), r.keyField(), rec, del, r.fkField(), r.field());
    }

    // ---------- JormClient ----------
    static String client(String pkg, List<EntityModel> models) {
        String fields = models.stream()
            .map(m -> "    private final " + fq(m) + " " + Names.decap(m.name()) + ";")
            .collect(joining("\n"));
        String assigns = models.stream()
            .map(m -> "        this." + Names.decap(m.name()) + " = new " + fq(m) + "(db);")
            .collect(joining("\n"));
        String accessors = models.stream()
            .map(m -> "    public " + fq(m) + " " + Names.decap(m.name()) + "() { return "
                      + Names.decap(m.name()) + "; }")
            .collect(joining("\n"));

        return """
            package %1$s;

            import dev.jorm.runtime.Db;
            import java.util.function.Consumer;
            import java.util.function.Function;
            import javax.sql.DataSource;

            public final class JormClient {
                private final Db db;
            %2$s

                public JormClient(DataSource dataSource) { this(new Db(dataSource)); }

                private JormClient(Db db) {
                    this.db = db;
            %3$s
                }

                /**
                 * Runs the work in one database transaction: commits if it returns normally, rolls back if it
                 * throws. Use the client passed to the lambda, not this one. Nested calls join the same transaction.
                 */
                public <T> T transaction(Function<JormClient, T> work) {
                    return db.transaction(tx -> work.apply(new JormClient(tx)));
                }

                /** Same as transaction(...) for work that returns nothing. */
                public void inTransaction(Consumer<JormClient> work) {
                    transaction(tx -> { work.accept(tx); return null; });
                }

            %4$s

                public Db db() { return db; }
            }
            """.formatted(pkg, fields, assigns, accessors);
    }

        private static boolean isNumeric(String javaType) {
        return switch (javaType) {
            case "java.lang.Integer", "java.lang.Long", "java.lang.Short",
                 "java.lang.Double", "java.lang.Float", "java.math.BigDecimal" -> true;
            default -> false;
        };
    }

    /** The expression that negates a number held in a variable called `by`. */
    private static String negate(String javaType) {
        return javaType.equals("java.math.BigDecimal")
            ? "java.util.Objects.requireNonNull(by).negate()"
            : "-java.util.Objects.requireNonNull(by)";
    }

    private static String fq(EntityModel m) { return m.pkg() + "." + m.name() + "Delegate"; }
}