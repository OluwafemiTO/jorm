# jorm: how the code works

This document explains the whole codebase as if you had never seen it. It goes from the big picture to every file. Read sections 1 to 3 first. After that, use the rest as a reference.

## 1. The idea in one page

jorm turns annotated Java classes into a typed database layer. There are **two separate moments** when jorm code runs, and nearly every confusion about the project comes from mixing them up.

**Compile time (your build).** Java's annotation-processing hook calls `JormProcessor` while `javac` compiles your project. The processor reads your `@Entity` classes (it never runs them), builds an in-memory description of your tables, and writes new `.java` files (records, builders, delegates, a client) plus a `jorm/snapshot.json` file. `javac` then compiles those new files in the same pass.

**Run time (your application).** The generated code calls the small library in `jorm-runtime`: it builds SQL text with bind parameters, runs it through JDBC and maps result rows into records.

**Migration time (a command you run).** The CLI or Maven plugin compares the compiled snapshot with the previous one, writes SQL, and applies it.

```
 your entities ──javac + JormProcessor──► generated .java + jorm/snapshot.json
                                                │                   │
                                  runtime: JormClient → SQL → DB    │
                                                                    ▼
                          migrate: snapshot vs migrations/snapshot.json ──► NNNN_name.sql ──apply──► DB
```

Key principle: **the entity classes are only a description.** You never create `User` objects. The generated records are what carry data.

## 2. Modules

| Module | Depends on | Role |
|---|---|---|
| `jorm-annotations` | nothing | The annotations you put on entities. They exist only in source code (`SOURCE` retention). |
| `jorm-schema` | nothing | The database-schema model, JSON snapshot, differ, SQL renderer, migration files and runner. No dependencies, so the processor can use it. |
| `jorm-runtime` | nothing | What generated code calls at run time: connection handling, SQL building, filters. |
| `jorm-processor` | annotations, schema | The annotation processor. Not used at run time. |
| `jorm-cli` | schema, picocli, Postgres driver | Command line: `migrate`, `apply`, `dev`. |
| `jorm-maven-plugin` | schema, Postgres driver | The same commands as Maven goals. |
| `example-app` | runtime, annotations; processor as a build-time tool | Demo entities, a demo `main`, and tests. |

The build order matters: processor before example-app. Maven does not infer that from `annotationProcessorPaths`, which is why the processor is also declared as a `provided` dependency.

## 3. Life of two operations

### 3.1 `db.user().findMany(q -> q.where(w -> w.email().endsWith("@x.com")).take(5))`

1. `db.user()` returns the `UserDelegate` created in the `JormClient` constructor.
2. `findMany(spec)` creates a `UserQuery` and runs your lambda against it. `where(...)` creates a `UserWhere` that shares the query's `conds` list. `w.email()` returns a `StringFilter` bound to column `email`, the list, and `w` itself.
3. `endsWith("@x.com")` adds `new Cond("email", Cmp.LIKE, "%@x.com")` to the list and returns `w`, so you can chain the next field.
4. `take(5)` stores `5`. Because there is no `orderBy`, the delegate adds `ORDER BY "id" ASC` for stable paging.
5. `Sql.select(...)` turns the conditions into `SELECT * FROM "users" WHERE "email" LIKE ? ORDER BY "id" ASC LIMIT ?` and appends `["%@x.com", 5]` to the parameter list.
6. `Db.query` borrows a connection, binds each parameter (`Jdbc.toJdbc` converts `Instant` and enums), runs the statement, and calls `UserDelegate.map` for each row.
7. `map` calls `Jdbc.get(rs, "email", String.class)` for each column and builds a `UserRecord`. Relation components are `null`.
8. `applyIncludes` runs any requested relation loaders. With none, the list is returned as is.

### 3.2 `mvn compile jorm:dev -Djorm.name=add_bio`

1. `compile`: the processor writes `target/classes/jorm/snapshot.json`.
2. `MigrateMojo` calls `MigrateService.migrate`. It loads the new snapshot and the previous one from `migrations/snapshot.json` (empty on the first run).
3. `Differ.diff` returns a list of operations, such as `AddColumn(users, bio)`.
4. `PostgresDialect.render` turns them into SQL text. `Migrations.create` writes `migrations/0003_add_bio.sql`, and then `migrations/snapshot.json` is overwritten with the new snapshot.
5. `Migrator.apply` takes a database advisory lock, ensures `_jorm_migrations` exists, checks that every applied migration's file still exists with the same checksum, and runs each pending file in its own transaction, recording its name and checksum.

## 4. `jorm-annotations`

All annotations use `@Retention(SOURCE)`: they are visible to the compiler and processor, and absent from compiled classes. That is why the processor and the entities must be compiled together.

- `@Entity`: marks a class.
- `@Table(name, indexes)`: table name and composite indexes. `indexes` holds `@Index` values.
- `@Index(name, fields, unique)`: a named composite index, usable only inside `@Table` (it has an empty `@Target`).
- `@Id`, `@GeneratedValue`: primary key and identity column.
- `@Column(name, length)`: column name override and `varchar` length.
- `@Unique`, `@Nullable`, `@Default(sql)`, `@UpdatedAt`: column constraints and behaviours. `@Nullable` has no `@Target`, so it can also be placed on generated record components.
- `@ManyToOne(onDelete)`, `@OneToMany(mappedBy)`, `@JoinColumn(name)`: relations. `OnDelete` is an enum that carries the SQL text (`SET NULL`).
- `@RenamedFrom(old)`: the previous database name of a table or column.

## 5. `jorm-schema`

### 5.1 The model
- `ColumnDef(name, type, nullable, generated, unique, defaultExpr, renamedFrom)`: one column. `generated` means identity.
- `ForeignKeyDef(column, refTable, refColumn, onDelete)`: one foreign key. Because it is a record, `equals` compares all four values, which the differ relies on.
- `IndexDef(name, columns, unique)`: a composite index.
- `TableDef(name, columns, primaryKey, foreignKeys, renamedFrom, indexes)`.
- `Schema(tables)` with `Schema.empty()`.

All of these use database names (snake_case), not Java names. Java names belong to the processor.

### 5.2 `Op`
A sealed interface of one record per kind of change: create/drop table, add/drop column, alter type, set nullable, set default, add/drop unique, add/drop foreign key, add/drop index, rename table, rename column. "Sealed" means all implementations are listed in one file, which keeps the dialect's `if` chain honest.

### 5.3 `Json`
A tiny JSON writer and parser so the processor has no dependencies. The writer pretty-prints maps, lists, strings, numbers, booleans and null. The parser is recursive descent (`value`, `object`, `array`, `string`, `number`). It exists because the processor's classpath should stay minimal.

### 5.4 `Snapshot`
`toJson` and `fromJson` convert a `Schema`. Tables and foreign keys are **sorted** so that the same schema always produces byte-identical output, which keeps git diffs clean. Optional keys (`renamedFrom`, `indexes`) are written only when present, and older files without them still load.

### 5.5 `Differ`: the heart of migrations
`diff(from, to)` works in these passes:
1. **Match tables.** Each table in `to` is paired with a table in `from` by name, or via `renamedFrom` when the old name exists in `from` and the new one does not. Column renames inside each pair are found the same way. This produces a `Match(old, now, columnRenames)`.
2. **Rename operations.** `RenameTable` and `RenameColumn` come first, so everything after can use the new names. The renames also carry the lists of unique and foreign-key columns, so the dialect can rename the matching constraints and indexes.
3. **Drop foreign keys** that changed or disappeared. An old foreign key is compared with the new ones after being translated through the renames (`translate`), so renaming a table does not drop and recreate the keys pointing at it.
4. **Create tables, then alter columns.** `diffColumns` compares each matched column's type, nullability, default and uniqueness, and detects added and dropped columns. Unsupported changes (primary key, identity) throw `IllegalStateException`.
5. **Indexes and foreign keys.** Changed or removed indexes are dropped, and new ones are added after the tables exist.
6. **Drop columns, then drop tables.** Last, so nothing still depends on them.

The final order is: renames, drop foreign keys, drop indexes, create tables, alter columns, add foreign keys, add indexes, drop columns, drop tables. Foreign keys are always added after all tables exist, so circular and self references work.

### 5.6 `PostgresDialect`
`render(op)` is an `instanceof` chain that returns SQL text. Facts to know:
- Identifiers are quoted by `q(...)`.
- Constraint names are derived: `pk_<table>`, `uq_<table>_<col>`, `fk_<table>_<col>`, `ix_<table>_<col>`. This is why renames also rename constraints, so later operations can find them by derived name.
- Destructive or risky operations start with a `-- WARNING` comment line. The CLI and plugin print those lines.
- A foreign key renders as the constraint plus a `CREATE INDEX` on the column. Dropping it renders both drops.
- `createTable` omits foreign keys on purpose (they come later as separate operations).

### 5.7 `Migration`, `Migrations`
`Migration(name, sql, checksum)`. `Migrations.list(dir)` reads every `*.sql` file in filename order, normalizes `\r\n` to `\n` (so Windows git settings cannot change the checksum), and computes SHA-256. `Migrations.create` finds the highest number in existing filenames, adds one, slugifies the name, and writes `NNNN_slug.sql`.

### 5.8 `Migrator`
`apply(dir)`:
1. Takes a session-level Postgres advisory lock so two runners cannot collide.
2. Creates `_jorm_migrations(name, checksum, applied_at)` if missing.
3. `verify`: every applied migration must still have a file with the same checksum, otherwise it throws. This is how edits to applied files are caught.
4. For each pending file, `run` turns off auto-commit, executes the whole file, inserts the bookkeeping row and commits. Any exception rolls back that migration. Postgres supports transactional DDL, so a half-applied migration cannot happen.
5. Releases the lock in `finally`.

### 5.9 `MigrateService`
The "migrate" use case, shared by the CLI and the plugin. It validates that a snapshot exists, diffs, refuses suspicious drop-and-add pairs (`renameHints`) unless told otherwise, writes the SQL file, then updates the saved snapshot. The snapshot is written **after** the SQL file, so a failure in between never loses a migration.

### 5.10 `MigrationStatus`
MigrationStatus reads the migrations folder and the _jorm_migrations table and reports each migration as applied, pending, edited or missing. It never changes anything.

## 6. `jorm-runtime`

### 6.1 `Db`
The only class that touches JDBC connections.
- `query(sql, params, mapper)`, `queryOne`, `execute`: each borrows a connection through `withConnection`, binds parameters with `setObject(Jdbc.toJdbc(value))`, runs, and maps rows.
- `withConnection` closes the connection after use **unless** it is the pinned connection of a transaction.
- `transaction(work)`: opens one connection, turns off auto-commit, runs your lambda with a new `Db` pinned to that connection, then commits, or rolls back on any exception. If you are already inside a transaction, it simply runs the lambda there (no savepoints). Auto-commit is restored afterwards, which matters for connection pools.

### 6.2 `Jdbc`
Conversions between Java and JDBC: `Instant` is written as `OffsetDateTime` in UTC, enums are written as their `name()`. `get(rs, column, type)` reads a value as the requested Java type, with special handling for `Instant` and enums.

### 6.3 `Cmp`, `Cond`, `Sort`
`Cond(column, cmp, value)` is one condition. `OR` and `NOT` conditions have no column and hold nested conditions in `value`. `Sort(column, desc)` is one ordering term.

### 6.4 `Sql`
Builds Postgres text. `select`, `count`, `update`, `delete`, `upsert` and `insertReturning` assemble statements. `where` joins conditions with `AND`. `render` turns one condition into SQL and adds its value to the parameter list, in order. `IN` becomes `IN (?, ?, ...)`, and empty lists become `FALSE` or `TRUE`. `OR` and `NOT` recurse through `group`. Nothing a user supplies is ever put into the SQL text, only into parameters. Identifiers come from the generated code and go through `quote`. An update value can be an Increment, which renders as col = col + ?. In an upsert the column is qualified with the table name, because inside ON CONFLICT an unqualified name clashes with excluded.

### 6.5 Filters and sort keys
`Filter<T, P>` records a `Cond` and returns the parent (`P`), which is what makes `w.email().endsWith("x").name().isNull()` chainable. `ComparableFilter` adds ranges, `StringFilter` adds `LIKE` helpers and escapes `\`, `%` and `_` in your input. `SortKey<P>` does the same for `asc()` and `desc()`.

### 6.6 Small types
`RowMapper<T>` (a `ResultSet` to `T`), `JormException`, and `NotFoundException`.

## 7. `jorm-processor`

### 7.1 Entry point: `JormProcessor`
Registered via `META-INF/services/javax.annotation.processing.Processor`, which is how `javac` discovers it. `process`:
1. Gets all `@Entity` classes in the round (later rounds find none and return early).
2. `EntityReader.read` for each class, then `RelationResolver.resolve` for all of them together.
3. Stops if any error was reported, checks that no two entities share a table name, and sorts by table name for deterministic output.
4. Writes each generated class through `Filer.createSourceFile`, and the snapshot through `createResource`. Passing the original elements lets the compiler know what the outputs came from.

### 7.2 `EntityReader`
Reads one class at a time using `javax.lang.model`, the compiler's view of your code. For each non-static, non-transient field it decides: relation or column.
- `readColumn` maps the type (boxing primitives, enums become varchar), computes the column name and length, nullability (`@Nullable`, never for primitives), validates `@Id`, `@GeneratedValue`, `@UpdatedAt` and `@RenamedFrom`, and builds a `ColumnModel`.
- `readRelation` checks that a `@ManyToOne` field's type is an `@Entity`, that a `@OneToMany` field is `List<Entity>`, applies the `onDelete` rule, and builds a `RelationModel`.
- Errors go through `Messager` attached to the exact element, so the compiler prints the file and line.

### 7.3 `RelationResolver`
The second pass exists because a relation needs facts about another entity (its primary key). It builds a lookup of all entities, then for each `@ManyToOne` **creates a foreign-key column** on the owning entity (name `<field><Pk>`, type copied from the target's primary key, column `<field>_<pk>` unless `@JoinColumn`). For each `@OneToMany`, it finds the matching `@ManyToOne` named by `mappedBy` and records the foreign-key field on the other side. It also converts `@Index` field names into database column names and makes sure index names are unique.

### 7.4 Models
- `ColumnModel`: one column, with helper methods. `inCreateInput` is false for generated ids. `requiredOnCreate` means non-null with no default. `enumeration` detects enum columns.
- `RelationModel`: a relation in two phases. The reader fills the raw facts, and the resolver adds the foreign-key field, the key field and the key type.
- `IndexModel`, `EntityModel`: containers.
- `SchemaBuilder`: converts the resolved models to the `jorm-schema` model, including foreign keys and indexes.
- `Names`: `snake` converts `createdAt` to `created_at`, and `decap` lowercases the first letter.

### 7.5 `Generator`
Each method returns the source text of one generated class using text blocks and `%1$s` placeholders (positional `String.formatted`). For an entity `User`:

| Generated class | How it works |
|---|---|
| `UserRecord` | A Java `record` with one component per column, then one per relation (annotated `@Nullable`, meaning "may not be loaded"). `withPosts(...)` methods copy the record with a relation filled in. |
| `UserCreateInput` | A private-constructor class with a `Builder`. Required fields are parameters of `builder(...)`; optional ones are setter methods. |
| `UserUpdateInput` | A `Map<String,Object> changes` of column to value. Each setter records one entry, so "not touched", "set to null" and "set to value" are distinguishable. |
| `UserWhere` | One method per field returning the right filter type, plus `or(...)` and `not(...)`. |
| `UserOrderBy`, `UserSelect`, `UserInclude` | One method per column (or relation), recording into a list, set or consumer. |
| `UserQuery` | Holds the conditions, sorts, select, include, take and skip for one call. |
| `UserDelegate` | The operations. Create inserts only the columns you set. Update, delete and bulk operations call `Sql`. The `load<Relation>` methods are the include loaders. |
| `JormClient` | One delegate per entity, plus `transaction`. |

How the include loaders work: for a one-to-many they collect the parents' ids and ask the child delegate for `WHERE fk IN (ids)`, group results by foreign key and copy each parent with its list. For a many-to-one they collect the foreign-key values, ask the parent delegate for `WHERE id IN (...)`, and attach each result. Both go through the target's public `findMany`, so filters, ordering and nested includes inside the include work for free.

## 8. `jorm-cli`
Built with picocli. `Main` registers `MigrateCmd`, `ApplyCmd` and `DevCmd`. Command classes are thin: option parsing, calling `MigrateService` or `Migrator`, and printing. Database defaults come from `JORM_URL`, `JORM_USER` and `JORM_PASSWORD`. `Main` calls `System.exit` only on failure so `mvn exec:java` is not killed on success.

## 9. `jorm-maven-plugin`
`JormMojo` holds parameters (`classesDirectory`, `migrationsDirectory`, `url`, `user`, `password`) and the two shared steps. `MigrateMojo`, `ApplyMojo` and `DevMojo` are goals built on those steps. Maven injects `@Parameter` fields by reflection, and `${project.basedir}` makes the paths project-relative. Running `mvn compile jorm:dev` guarantees the snapshot is fresh because `compile` runs first.

## 10. `example-app`
`User`, `Post`, `Tag` and `PostTag` are entities that exercise every feature. `Main` is a demo. `DifferTest` (in `jorm-schema`) tests the differ with hand-built schemas, with no database. `JormIntegrationTest` starts a real Postgres in Docker, applies the real migrations folder and exercises the generated API.

## 11. Design decisions and trade-offs

- **Annotation processor instead of reflection.** Types are checked at compile time and there is no run-time scanning, but the processor must run (see Troubleshooting in the README).
- **Records for output, builders for input.** One record cannot be both "everything present" and "mostly optional". Three shapes (record, create input, update input) solve it.
- **Snapshot diffing instead of live introspection.** Migration generation needs no database, but the snapshot file must be committed.
- **Foreign keys after tables.** Simpler ordering and supports cycles.
- **Batched include instead of joins.** Avoids row explosion and N+1, at the cost of one query per relation level.
- **Text-block code generation.** Easy to read and edit, but there is no automatic check that the generated text is valid Java until `javac` compiles it.
- **Postgres-specific SQL** in `Sql` and `PostgresDialect`. Supporting another database would mean extracting a dialect interface.

## 12. Where to look when something breaks

| Problem | Look at |
|---|---|
| Generated code does not compile | `target/generated-sources/annotations`, and the matching `Generator` method |
| Entity error message | `EntityReader` or `RelationResolver` (messages start with `jorm:`) |
| Wrong SQL at run time | `Sql.render` and the generated delegate |
| Wrong migration | `Differ` (what changed) and `PostgresDialect` (how it is written) |
| Migration refused | `Migrator.verify` |
| Query returns unexpected nulls | `select` and `include` semantics: null means not selected or not loaded |

## 13. Glossary

- **Annotation processor:** code `javac` runs during compilation that can read your classes and generate new ones.
- **Delegate:** the generated class that holds an entity's operations.
- **Snapshot:** a JSON description of the whole schema.
- **Differ:** compares two snapshots and lists changes.
- **Bind parameter:** a `?` in SQL whose value is sent separately, which prevents SQL injection.
- **Identity column:** an auto-incrementing column managed by Postgres.
- **Advisory lock:** an application-level lock held in the database, used so two migration runners do not collide.