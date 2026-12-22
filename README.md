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
- With `select`,