# jorm

A small ORM for Java and PostgreSQL. You write annotated entity classes, as in Hibernate. At compile time jorm generates the rest, as Prisma does: typed result records, typed create and update inputs, a typed query builder, a client, and SQL migration files that it can also apply for you.

> **Status: experimental (0.1.0).** Fine for side projects and learning. Read [Limits](#limits) before relying on it.

## What you get

- **Entities are plain classes.** No separate schema file.
- **Everything else is generated at compile time**: records, inputs, filters, sorting, select, include, a delegate per entity, and one `JormClient`.
- **Type safety.** A misspelled field or a filter of the wrong type does not compile.
- **Migrations are generated and applied by jorm.** They are plain `.sql` files, with checksums to detect edits.
- **Safe queries.** Every value is a bind parameter.

## Requirements

- JDK 17 or newer
- Maven 3.9 or newer
- PostgreSQL 12 or newer
- Docker (only for the integration tests)

## Install

jorm is not published yet. Install it into your local Maven repository:

```bash
git clone <this repo> jorm
cd jorm
mvn clean install -DskipTests
```

## Quick start

**1. Add jorm to your project's `pom.xml`.**

```xml
<dependencies>
  <dependency><groupId>dev.jorm</groupId><artifactId>jorm-annotations</artifactId><version>0.1.0-SNAPSHOT</version></dependency>
  <dependency><groupId>dev.jorm</groupId><artifactId>jorm-runtime</artifactId><version>0.1.0-SNAPSHOT</version></dependency>
  <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId><version>42.7.4</version></dependency>
</dependencies>

<build>
  <plugins>
    <plugin>
      <groupId>org.apache.maven.plugins</groupId>
      <artifactId>maven-compiler-plugin</artifactId>
      <version>3.13.0</version>
      <configuration>
        <annotationProcessorPaths>
          <path><groupId>dev.jorm</groupId><artifactId>jorm-processor</artifactId><version>0.1.0-SNAPSHOT</version></path>
          <path><groupId>dev.jorm</groupId><artifactId>jorm-annotations</artifactId><version>0.1.0-SNAPSHOT</version></path>
          <path><groupId>dev.jorm</groupId><artifactId>jorm-schema</artifactId><version>0.1.0-SNAPSHOT</version></path>
        </annotationProcessorPaths>
        <compilerArgs>
          <!-- optional: where the generated JormClient goes (default: jorm.generated) -->
          <arg>-Ajorm.package=com.myapp.db</arg>
        </compilerArgs>
      </configuration>
    </plugin>
  </plugins>
</build>
```

Use `annotationProcessorPaths` exactly like this. A plain dependency is not enough, because JDK 23 and newer no longer run processors found on the classpath.

**2. Write an entity.**

```java
package com.myapp.user;

import dev.jorm.annotations.*;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {
    @Id @GeneratedValue
    Integer id;

    @Unique
    String email;

    @Nullable
    String name;

    @Default("now()")
    Instant createdAt;
}
```

**3. Compile.** `mvn compile` generates `UserRecord`, `UserCreateInput`, `UserDelegate`, `JormClient` and the rest.

**4. Create and apply the first migration.**

```bash
./jorm.sh migrate --name init --classes /path/to/app/target/classes --dir /path/to/app/migrations
./jorm.sh apply --dir /path/to/app/migrations --url jdbc:postgresql://localhost:5432/mydb
```

**5. Use it.**

```java
JormClient db = new JormClient(dataSource);

UserRecord ada = db.user().create(UserCreateInput.builder("ada@example.com").name("Ada").build());
Optional<UserRecord> found = db.user().findByEmail("ada@example.com");
```

## Defining entities

### Annotations

| Annotation | On | Meaning |
|---|---|---|
| `@Entity` | class | Marks an entity. The class must be in a named package. |
| `@Table(name, indexes)` | class | Table name (default: snake_case of the class name), plus composite indexes. |
| `@Id` | field | Primary key. Exactly one per entity. |
| `@GeneratedValue` | field | Identity column. Only on `Integer` or `Long` ids. |
| `@Column(name, length)` | field | Column name (default: snake_case of the field) and `varchar` length for strings (default 255). |
| `@Unique` | field | Unique constraint, plus a generated `findByX`. |
| `@Nullable` | field | The column allows NULL. Without it, the column is `NOT NULL`. |
| `@Default("sql")` | field | Raw SQL default, such as `"now()"` or `"'USER'"`. The field becomes optional on create. |
| `@RenamedFrom("old")` | class, field | The previous database name, so a rename is not a drop plus add. |
| `@ManyToOne(onDelete)` | field | Owning side of a relation. Creates a foreign key column. |
| `@OneToMany(mappedBy)` | field | Inverse side: a `List<Other>` with no column of its own. |
| `@JoinColumn(name)` | field | Overrides the foreign key column name. |
| `@Index(name, fields, unique)` | inside `@Table` | Composite index or unique constraint. |

Fields that are `static` or `transient` are ignored. Primitive fields (`int`) are never nullable.

### Supported types

| Java | SQL |
|---|---|
| `String` | `varchar(255)` (change with `@Column(length = n)`) |
| `Integer`, `int` | `integer` |
| `Long`, `long` | `bigint` |
| `Short`, `short` | `smallint` |
| `Boolean`, `boolean` | `boolean` |
| `Double`, `double` | `double precision` |
| `Float`, `float` | `real` |
| `BigDecimal` | `numeric` |
| `Instant` | `timestamptz` |
| `LocalDate` | `date` |
| `LocalDateTime` | `timestamp` |
| `UUID` | `uuid` |
| any enum | `varchar(255)` holding `name()` |

Make an enum `public` if code outside its package uses the generated records.

### Naming conventions

Constraint names are derived from table and column names, so keep them in mind when reading migrations: `pk_<table>`, `uq_<table>_<column>`, `fk_<table>_<column>`, `ix_<table>_<column>`.

## What is generated

For an entity `User`, in the same package as the entity:

| Class | Purpose |
|---|---|
| `UserRecord` | Immutable result. Every column, plus a component per relation. |
| `UserCreateInput` | Builder for `create`. Required fields are arguments of `builder(...)`. |
| `UserUpdateInput` | Patch for `update`. Only the setters you call are written. |
| `UserWhere` | Typed filters. |
| `UserOrderBy` | Typed sorting. |
| `UserSelect` | Typed column selection. |
| `UserInclude` | Typed relation loading. |
| `UserQuery` | Combines where, orderBy, include, select, take and skip. |
| `UserDelegate` | The operations: `create`, `findMany`, `update`, `delete`, and so on. |

One `JormClient` is generated for the whole project. It exposes `db.user()`, `db.post()` and so on.

Do not hand-write classes with these names in the same package.

## Reading data

```java
Optional<UserRecord> a = db.user().findById(1);
Optional<UserRecord> b = db.user().findByEmail("ada@example.com");   // one per @Unique field
Optional<UserRecord> c = db.user().findFirst(q -> q.where(w -> w.name().isNull()).orderBy(o -> o.id().desc()));
List<UserRecord> all   = db.user().findMany();
long total             = db.user().count();
long admins            = db.user().count(w -> w.role().eq(User.Role.ADMIN));
```

## Filtering

```java
db.user().findMany(q -> q.where(w -> w
    .email().endsWith("@example.com")
    .name().isNotNull()
    .createdAt().gte(since)));
```

Conditions on different fields chain, and everything is ANDed. Calling `where` twice also ANDs.

| Field type | Methods |
|---|---|
| any | `eq`, `not`, `in`, `notIn`, `isNull`, `isNotNull` |
| numbers, dates, timestamps, `UUID`, `BigDecimal` | also `gt`, `gte`, `lt`, `lte`, `between` (inclusive) |
| `String` | also `contains`, `startsWith`, `endsWith` (case-sensitive; `%` and `_` in your input are escaped) |
| `Boolean`, enums | only the "any" methods |

Semantics worth knowing:

- `eq(null)` means `IS NULL`, and `not(null)` means `IS NOT NULL`.
- `in(emptyList)` matches nothing, and `notIn(emptyList)` matches everything.
- `not(x)` uses SQL `<>`, so rows where the column is NULL are not matched.

### OR and NOT

```java
db.user().findMany(q -> q.where(w -> w
    .email().endsWith("@example.com")
    .or(a -> a.role().eq(User.Role.ADMIN),     // (role = ADMIN)
        a -> a.name().isNull())                //  OR (name IS NULL)
    .not(n -> n.name().startsWith("test"))));  // AND NOT (name LIKE 'test%')
```

Each `or` branch is its own AND group. `not(...)` negates everything inside it.

## Sorting, paging, selecting

```java
db.user().findMany(q -> q
    .orderBy(o -> o.createdAt().desc().id().asc())
    .skip(40).take(20)
    .select(s -> s.id().email()));
```

- If you use `take` or `skip` without `orderBy`, jorm orders by the primary key so pages are stable.
- With `select`, columns you did not select come back as `null` in the record. The primary key is always fetched.
- For JSON output, configure Jackson with `NON_NULL` inclusion so those nulls are omitted.

## Writing data

### Create

```java
UserRecord u = db.user().create(
    UserCreateInput.builder("ada@example.com")   // required fields are arguments
        .name("Ada")                              // optional fields are setters
        .build());
```

A field is required when it is non-nullable, has no `@Default`, and is not a generated id. Forgetting one is a compile error.

### Update

```java
db.user().update(1, d -> d.name(null).email("new@example.com"));
```

- Only the setters you call are written. Untouched fields are left alone.
- `name(null)` writes SQL `NULL` on a nullable column.
- Setting a non-nullable field to `null` throws immediately.
- Primary keys cannot be updated.
- `update` returns the new record, or throws `NotFoundException` if the id does not exist.

### Bulk operations

```java
int changed = db.user().updateMany(w -> w.email().startsWith("test+"), d -> d.name("Tester"));
int removed = db.user().deleteMany(w -> w.createdAt().lt(cutoff));
db.user().updateAll(d -> d.role(User.Role.USER));   // every row, explicit on purpose
db.user().deleteAll();
```

`updateMany` and `deleteMany` refuse to run with no conditions. Use `updateAll` or `deleteAll` when you mean every row.

### Delete one

```java
UserRecord gone = db.user().delete(1);   // returns the deleted row, or throws NotFoundException
```

### Batch insert and upsert

```java
List<UserRecord> rows = db.user().createMany(List.of(in1, in2));      // one transaction

UserRecord u = db.user().upsertByEmail(                                // one per @Unique field
    UserCreateInput.builder("ada@example.com").name("Ada").build(),   // insert this...
    c -> c.name("Ada (seen again)"));                                  // ...or apply this if the email exists
```

### Automatic update timestamps

`@UpdatedAt Instant updatedAt;` is set to the current time on every update (`update`, `updateMany`, `updateAll`, upsert conflict). It implies `DEFAULT now()` and has no setter.

## Relations

```java
@Entity @Table(name = "users")
public class User {
    @Id @GeneratedValue Integer id;
    String email;
    @OneToMany(mappedBy = "author") List<Post> posts;
}

@Entity @Table(name = "posts")
public class Post {
    @Id @GeneratedValue Integer id;
    String title;
    @ManyToOne(onDelete = OnDelete.CASCADE) User author;
}
```

You declare only the relation. jorm generates the foreign key column (`author_id`) and exposes it as a normal field: `PostCreateInput.builder(title, authorId)`, `w.authorId().eq(1)`, `PostRecord.authorId()`.

- **`onDelete`**: `RESTRICT` (default), `CASCADE` or `SET_NULL`. `SET_NULL` requires `@Nullable` on the relation field.
- **Nullable relation**: put `@Nullable` on the field to allow a missing parent.
- **Every foreign key column is indexed** automatically.

### Loading relations with `include`

```java
UserRecord u = db.user().findById(1, q -> q
    .include(i -> i.posts(p -> p
        .where(w -> w.title().contains("Hello"))
        .orderBy(o -> o.id().desc())
        .include(x -> x.author())))).orElseThrow();
```

- Each included relation costs **one extra query per level** (`WHERE fk IN (...)`), never one per row.
- Nested includes, filters and ordering work inside an include.
- `take` and `skip` are rejected inside an include, because a limit would apply across all parents.
- In records, a relation component is `null` when it was **not loaded**, and `[]` when it was loaded and empty. Copy a record with a relation loaded using `withPosts(...)`.

### Many-to-many

Use an explicit join entity with a unique pair:

```java
@Entity @Table(name = "post_tags",
        indexes = @Index(name = "uq_post_tags_pair", fields = {"post", "tag"}, unique = true))
public class PostTag {
    @Id @GeneratedValue Integer id;
    @ManyToOne(onDelete = OnDelete.CASCADE) Post post;
    @ManyToOne(onDelete = OnDelete.CASCADE) Tag tag;
}
```

Load it with a nested include: `i.postTags(pt -> pt.include(x -> x.tag()))`.

### Composite indexes

`@Table(indexes = @Index(name = "...", fields = {...}, unique = true|false))`. Fields are Java names, and a `@ManyToOne` field name stands for its foreign key column. Index names must be unique across the schema.

## Transactions

```java
UserRecord u = db.transaction(tx -> {
    UserRecord created = tx.user().create(...);
    tx.post().create(...);
    return created;              // commit
});                              // any exception: rollback

db.inTransaction(tx -> { ... }); // same, for work that returns nothing
```

- Use the `tx` client inside the lambda, never the outer one, and never from another thread.
- Calling `transaction` again inside joins the same transaction. There are no savepoints.
- Any exception rolls everything back, including database errors.

## Migrations

jorm compares your entities with the last snapshot and writes SQL.

1. Change an entity.
2. `mvn compile` (this regenerates the snapshot).
3. `migrate` writes `migrations/NNNN_name.sql` and updates `migrations/snapshot.json`.
4. **Read the SQL.** Lines starting with `-- WARNING` need attention.
5. `apply` runs pending migrations, each in its own transaction.

Commit `migrations/`, including `snapshot.json`, together with the entity change.

| Thing | Detail |
|---|---|
| Applied migrations | Recorded in table `_jorm_migrations` (name, checksum, time). |
| Editing an applied file | Refused (checksum mismatch). Add a new migration instead. |
| Editing an unapplied file | Fine. |
| Concurrent runners | A Postgres advisory lock serializes them. |
| Missing file for an applied migration | Refused. |

What the differ handles: create and drop tables; add, drop and alter columns (type, nullability, default, unique); foreign keys; indexes; renames.

### Renames

```java
@RenamedFrom("body") @Nullable String content;       // column rename
@Entity @Table(name = "articles") @RenamedFrom("posts")   // table rename
```

The hint is used only when the old name exists in the last snapshot, so you can delete it afterwards. Without it, a rename is a drop plus an add, which loses data. If a dropped and an added column have the same type, `migrate` stops and asks you to add `@RenamedFrom` or pass `--accept-drops`.

Renaming a relation field changes its generated foreign key column. Keep the old one with `@JoinColumn(name = "author_id")`.

### Maven plugin (recommended)

Add to your `pom.xml`:

```xml
<plugin>
  <groupId>dev.jorm</groupId>
  <artifactId>jorm-maven-plugin</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <configuration>
    <url>jdbc:postgresql://localhost:5432/mydb</url>
    <user>postgres</user>
    <password>${env.JORM_PASSWORD}</password>
  </configuration>
</plugin>
```

| Command | Does |
|---|---|
| `mvn compile jorm:migrate -Djorm.name=add_bio` | Diff and write a migration file |
| `mvn jorm:apply` | Apply pending migrations |
| `mvn compile jorm:dev -Djorm.name=add_bio` | Migrate, then apply |

Options: `-Djorm.dir`, `-Djorm.url`, `-Djorm.user`, `-Djorm.password`, `-Djorm.acceptDrops=true`. Migrations live in `<project>/migrations` by default. The standalone CLI (`jorm-cli`) still exists for non-Maven projects.

## Project layout

Entities can live in any package, for example one folder per feature. Generated classes are placed next to each entity. Only `JormClient` is in one place.

Rules:

- All entities must be in **one Maven module**.
- Entity class names must be unique across the project.
- Make entities and enums `public` if other packages use their generated types.

## Spring Boot

```java
@Configuration
class JormConfig {
    @Bean
    JormClient jormClient(DataSource dataSource) {
        return new JormClient(new TransactionAwareDataSourceProxy(dataSource));
    }
}
```

Add `spring.jackson.default-property-inclusion=non_null` so unloaded relations and unselected fields are not serialized. Use either Spring's `@Transactional` or `db.transaction(...)` for a given unit of work, not both nested.

## Testing your app

Use Testcontainers and apply your real migrations, which also verifies that they work from scratch:

```java
@Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");

@BeforeAll static void setUp() throws Exception {
    PGSimpleDataSource ds = new PGSimpleDataSource();
    ds.setUrl(PG.getJdbcUrl()); ds.setUser(PG.getUsername()); ds.setPassword(PG.getPassword());
    new Migrator(ds).apply(Path.of("migrations"));
    db = new JormClient(ds);
}
```

## Raw SQL

```java
List<UserRecord> rows = db.db().query(
    "SELECT * FROM users WHERE created_at > now() - interval '1 day'",
    List.<Object>of(),            // bind parameters, in order
    UserDelegate::fromRow);       // available after the data-features step; or write a RowMapper
```

`db.db().execute(sql, params)` runs INSERT, UPDATE and DELETE and returns the affected row count.

## Errors

| Exception | When |
|---|---|
| `JormException` | A SQL error (the message contains the SQL), or a guard such as `deleteMany` with no condition. |
| `NotFoundException` | `update` or `delete` by id when the row does not exist. |
| `IllegalArgumentException` | Negative `take` or `skip`; a database value that is not a valid enum constant. |
| `NullPointerException` | Required builder arguments, or setting a non-nullable field to null. |

Mistakes in entities are compile errors prefixed `jorm:` and point at the exact field.

## Limits

- PostgreSQL only.
- All entities in one Maven module.
- One primary key column per entity (no composite keys).
- No implicit many-to-many or one-to-one relations (use a join entity).
- No filtering across relations (`w.author().email()...`), and no relation counts.
- No `take` or `skip` per parent inside `include`.
- An `include` binds one parameter per parent row, so more than about 32,000 parents in one query will fail.
- Enums are stored as text with no `CHECK` constraint.
- No connection pool. Bring your own `DataSource` (HikariCP, Spring's).
- Changing the primary key, or toggling `@GeneratedValue` on an existing column, is not supported by the differ.
- Constraint and index names over 63 characters are rejected by Postgres.

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| `package jorm.generated does not exist` on a clean build | The processor did not run. Use `annotationProcessorPaths` as shown above, and build from the project root. |
| IDE shows red `JormClient` | Enable annotation processing, and mark `target/generated-sources/annotations` as a generated sources root. |
| `jorm: ...` compile error | An entity problem. The message names the field. |
| `No snapshot at ...` | Compile the project first. |
| `Migration X was edited after it was applied` | Restore the file from git and add a new migration. |
| `-- WARNING: ... NOT NULL with no default` | Add `@Default` or make the field `@Nullable`. |
| `take/skip are not supported inside include` | Move paging to the parent query. |

## License

See `LICENSE`.