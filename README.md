# jorm

A small ORM for Java and PostgreSQL. You write plain annotated classes describing your tables, and jorm generates the rest at compile time: typed result records, typed create and update inputs, a typed query builder, a database client, and the SQL migration files that create and change your tables.

> **Status: experimental (0.1.0).** Good for side projects and learning. Read [Limits](#34-limits) before relying on it for anything important.

## Table of contents

**[Quick find](#quick-find)**

**[Part 1: Getting started](#part-1-getting-started)** (do these in order, once)
1. [What is jorm?](#1-what-is-jorm)
2. [Java in five minutes](#2-java-in-five-minutes)
3. [Install the tools](#3-install-the-tools)
4. [Install jorm on your machine](#4-install-jorm-on-your-machine)
5. [Create a Spring Boot project](#5-create-a-spring-boot-project)
6. [Connect jorm to the project](#6-connect-jorm-to-the-project)
7. [Start PostgreSQL](#7-start-postgresql)
8. [Write your first entity](#8-write-your-first-entity)
9. [Generate the code](#9-generate-the-code)
10. [Create the tables](#10-create-the-tables)
11. [Build a first endpoint](#11-build-a-first-endpoint)

**[Part 2: Using jorm](#part-2-using-jorm)** (look things up as you need them)

12. [Defining entities](#12-defining-entities)
13. [Creating rows](#13-creating-rows)
14. [Reading rows](#14-reading-rows)
15. [Filtering](#15-filtering)
16. [Sorting, paging and selecting](#16-sorting-paging-and-selecting)
17. [Updating rows](#17-updating-rows)
18. [Deleting rows](#18-deleting-rows)
19. [Relations](#19-relations)
20. [Loading relations with include](#20-loading-relations-with-include)
21. [Many-to-many](#21-many-to-many)
22. [Indexes and uniqueness](#22-indexes-and-uniqueness)
23. [Transactions](#23-transactions)
24. [Batch insert and upsert](#24-batch-insert-and-upsert)
25. [Raw SQL](#25-raw-sql)
26. [Errors](#26-errors)

**[Part 3: Working on a real project](#part-3-working-on-a-real-project)**

27. [Changing your schema](#27-changing-your-schema)
28. [Renaming tables and columns](#28-renaming-tables-and-columns)
29. [REST API patterns](#29-rest-api-patterns)
30. [Project layout](#30-project-layout)
31. [Testing](#31-testing)
32. [Deploying](#32-deploying)
33. [Cheat sheet](#33-cheat-sheet)
34. [Limits](#34-limits)
35. [Troubleshooting](#35-troubleshooting)

## Quick find

| I want to... | Go to |
|---|---|
| Set everything up from nothing | [Part 1](#part-1-getting-started) |
| Define a table (types, defaults, enums, UUID ids) | [12](#12-defining-entities) |
| Insert a row | [13](#13-creating-rows), [24](#24-batch-insert-and-upsert) |
| Fetch one row or many rows | [14](#14-reading-rows) |
| Filter (text, numbers, dates, null, OR/NOT, search forms) | [15](#15-filtering) |
| Sort, paginate, or fetch only some columns | [16](#16-sorting-paging-and-selecting) |
| Change a row | [17](#17-updating-rows) |
| Delete rows | [18](#18-deleting-rows) |
| Link tables and load related rows | [19](#19-relations), [20](#20-loading-relations-with-include) |
| Tags, categories, many-to-many | [21](#21-many-to-many) |
| Make a column unique, add an index | [22](#22-indexes-and-uniqueness) |
| Do several things atomically | [23](#23-transactions) |
| Insert many rows, or insert-or-update | [24](#24-batch-insert-and-upsert) |
| Write custom SQL | [25](#25-raw-sql) |
| Turn database errors into HTTP responses | [26](#26-errors), [29](#29-rest-api-patterns) |
| Add or change a column later | [27](#27-changing-your-schema) |
| Rename something without losing data | [28](#28-renaming-tables-and-columns) |
| Write tests | [31](#31-testing) |
| Put it on a server | [32](#32-deploying) |
| Something is broken | [35](#35-troubleshooting) |

---

## Part 1: Getting started

### 1. What is jorm?

When you build an application with a database, you normally write the same code over and over: SQL strings, code that turns rows into objects, and scripts that change the tables. jorm writes that code for you.

You describe each table once, as a small Java class:

```java
@Entity
public class User {
    @Id @GeneratedValue Integer id;
    @Unique String email;
    @Nullable String name;
}
```

At compile time, jorm generates everything around it:

| You write | jorm generates |
|---|---|
| The `User` class | `UserRecord`: an immutable object holding a row from the database |
| | `UserCreateInput`: a builder for inserting rows, where required fields are enforced by the compiler |
| | `UserUpdateInput`: a patch for changing only some fields |
| | `UserWhere`, `UserOrderBy`, `UserSelect`, `UserInclude`: typed filters, sorting, column selection and relation loading |
| | `UserDelegate`: the operations (`create`, `findMany`, `update`, `delete`, and more) |
| | `JormClient`: one object that gives you access to every table |
| | SQL migration files that create and change the tables for you |

The main benefit is that mistakes become compile errors. `w.emial()` (a typo) does not compile, and neither does `w.name().gt(5)` (a number comparison on text).

**jorm is not** Hibernate or JPA, and it works only with PostgreSQL. Do not add Spring Data JPA to the same project. Both libraries have annotations called `@Entity`, `@Id` and `@Table`, and importing the wrong one is an easy mistake.

### 2. Java in five minutes

If you already know Java, skip to [section 3](#3-install-the-tools). These are the only language features this guide leans on.

**Records** are immutable bundles of values. Each value gets an accessor named after it.

```java
record Point(int x, int y) {}

Point p = new Point(1, 2);
p.x();   // 1
```

Every row jorm returns is a record: `user.email()`, `user.createdAt()`.

**Lambdas** are small unnamed functions. `w -> w.email().eq("a@b.com")` means "given a thing called `w`, do `w.email().eq("a@b.com")`". jorm uses lambdas for filters:

```java
db.user().findMany(q -> q.where(w -> w.email().eq("a@b.com")));
```

Read it as: "find many users, where the email equals a@b.com".

**Optional** is a box that may be empty. Methods that look up one row return `Optional`, because the row may not exist.

```java
Optional<UserRecord> maybe = db.user().findById(1);

maybe.isPresent();                       // true or false
maybe.orElseThrow();                     // the user, or an exception if there is none
maybe.map(UserRecord::email).orElse("unknown");   // transform, with a fallback
```

**Annotations** are labels starting with `@` that attach information to a class or field. `@Unique` on a field means "this column must be unique".

**Lists:** `List.of("a", "b")` makes a fixed list, and `list.stream().map(...).toList()` transforms one.

**Maven** builds the project. `pom.xml` lists the libraries you use. `mvn compile` compiles, and `mvn clean install` cleans and builds everything. Compiled output goes in the `target/` folder, which you never edit or commit.

### 3. Install the tools

| Tool | Check it with | Notes |
|---|---|---|
| JDK 17 or newer | `java -version` | Any distribution works (Temurin, Oracle, and so on). |
| Maven 3.9 or newer | `mvn -v` | Spring Boot projects also include `./mvnw`, a Maven that downloads itself, so you can use that instead. |
| Docker | `docker --version` | Used to run PostgreSQL, and for tests. |
| An editor | | IntelliJ IDEA Community is a good choice. |
| `curl` | `curl --version` | To try your API. |
| Git | `git --version` | |

On macOS with Homebrew: `brew install openjdk@21 maven git` and install Docker Desktop.

### 4. Install jorm on your machine

jorm is not published to Maven Central yet, so you build it once and install it into your local Maven repository (`~/.m2`).

```bash
git clone <the jorm repository url> jorm
cd jorm
mvn clean install -DskipTests
```

Check that it worked:
```bash
ls ~/.m2/repository/dev/jorm
# expect: jorm-annotations  jorm-cli  jorm-maven-plugin  jorm-parent  jorm-processor  jorm-runtime  jorm-schema ...
```

Optional but useful: teach Maven the short name `jorm:` for commands, in `~/.m2/settings.xml` (create the file if it doesn't exist):
```xml
<settings>
  <pluginGroups>
    <pluginGroup>dev.jorm</pluginGroup>
  </pluginGroups>
</settings>
```

Repeat `mvn clean install` in the jorm folder whenever you update jorm itself.

### 5. Create a Spring Boot project

You can use the website <https://start.spring.io> or the command line.

**Website settings:** Project **Maven**, Language **Java**, newest stable Spring Boot, Group `com.example`, Artifact `blog`, Packaging **Jar**, Java **17** or newer. Add these dependencies: **Spring Web**, **JDBC API**, **PostgreSQL Driver**. Click Generate, unzip, and open the folder in your editor.

**Command line:**
```bash
curl https://start.spring.io/starter.zip \
  -d type=maven-project -d language=java \
  -d groupId=com.example -d artifactId=blog -d name=blog -d packageName=com.example.blog \
  -d javaVersion=17 -d dependencies=web,jdbc,postgresql \
  -o blog.zip
unzip blog.zip -d blog
cd blog
```

Do not add Lombok or Spring Data JPA for this guide.

### 6. Connect jorm to the project

You make three changes: `pom.xml`, `application.properties`, and one small configuration class.

**`pom.xml`: add to `<dependencies>`:**
```xml
<dependency>
  <groupId>dev.jorm</groupId>
  <artifactId>jorm-annotations</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
<dependency>
  <groupId>dev.jorm</groupId>
  <artifactId>jorm-runtime</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

**`pom.xml`: add inside `<build><plugins>`** (next to the existing `spring-boot-maven-plugin`):
```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <annotationProcessorPaths>
      <path>
        <groupId>dev.jorm</groupId>
        <artifactId>jorm-processor</artifactId>
        <version>0.1.0-SNAPSHOT</version>
      </path>
      <path>
        <groupId>dev.jorm</groupId>
        <artifactId>jorm-annotations</artifactId>
        <version>0.1.0-SNAPSHOT</version>
      </path>
      <path>
        <groupId>dev.jorm</groupId>
        <artifactId>jorm-schema</artifactId>
        <version>0.1.0-SNAPSHOT</version>
      </path>
    </annotationProcessorPaths>
    <compilerArgs>
      <!-- where the generated JormClient goes -->
      <arg>-Ajorm.package=com.example.blog.db</arg>
    </compilerArgs>
  </configuration>
</plugin>

<plugin>
  <groupId>dev.jorm</groupId>
  <artifactId>jorm-maven-plugin</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <configuration>
    <url>jdbc:postgresql://localhost:5432/blog</url>
    <user>postgres</user>
    <password>postgres</password>
  </configuration>
</plugin>
```

The first plugin block is what makes jorm run during compilation. Use `annotationProcessorPaths` exactly as shown. A plain dependency is not enough, because recent JDKs (23 and newer) no longer run processors they merely find on the classpath. The second plugin block adds the migration commands (`mvn jorm:...`).

**`src/main/resources/application.properties`:**
```properties
spring.application.name=blog
spring.datasource.url=jdbc:postgresql://localhost:5432/blog
spring.datasource.username=postgres
spring.datasource.password=postgres

# leave out fields that are null (unloaded relations, unselected columns) from JSON responses
spring.jackson.default-property-inclusion=non_null
```

**`src/main/java/com/example/blog/config/JormConfig.java`:**
```java
package com.example.blog.config;

import com.example.blog.db.JormClient;
import javax.sql.DataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JormConfig {
    @Bean
    public JormClient jormClient(DataSource dataSource) {
        return new JormClient(dataSource);   // Spring's DataSource is already a connection pool (HikariCP)
    }
}
```
Your editor will show `JormClient` in red until you do [section 9](#9-generate-the-code). That is expected.

### 7. Start PostgreSQL

```bash
docker run --name blog-pg -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=blog \
  -p 5432:5432 -d postgres:16
```
Check that it is running with `docker ps`. Open a SQL prompt any time with:
```bash
docker exec -it blog-pg psql -U postgres -d blog
```
If port 5432 is already taken on your machine, use `-p 5434:5432` and change the three places that mention the port (`application.properties` and the plugin's `<url>`).

### 8. Write your first entity

Create two files in `src/main/java/com/example/blog/user/`.

**`Role.java`**
```java
package com.example.blog.user;

public enum Role { USER, ADMIN }
```

**`User.java`**
```java
package com.example.blog.user;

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

    @Nullable @Column(length = 500)
    String bio;

    @Default("'USER'")
    Role role;

    @Default("true")
    Boolean active;

    @Default("now()")
    Instant createdAt;

    @UpdatedAt
    Instant updatedAt;
}
```

What to notice:

- The fields have **no `private`, no getters, no setters, no constructor.** This is deliberate. You never create `User` objects. The class only describes the table, and the generated records carry the data.
- A field is **required** (`NOT NULL`) unless you add `@Nullable`.
- `@Default` holds raw SQL. A text default needs its own quotes inside the Java string: `"'USER'"`.
- `@UpdatedAt` is set to the current time automatically whenever a row is updated.
- `id` is generated by the database (`@GeneratedValue`).

### 9. Generate the code

```bash
mvn compile
```

Now look in `target/generated-sources/annotations/`:

```
com/example/blog/db/JormClient.java
com/example/blog/user/UserRecord.java
com/example/blog/user/UserCreateInput.java
com/example/blog/user/UserUpdateInput.java
com/example/blog/user/UserWhere.java
com/example/blog/user/UserOrderBy.java
com/example/blog/user/UserSelect.java
com/example/blog/user/UserInclude.java
com/example/blog/user/UserQuery.java
com/example/blog/user/UserDelegate.java
```

These files are regenerated on every build. Do not edit them, and do not commit `target/`. Generated classes sit next to their entity (in the `user` package), and only `JormClient` sits in the `db` package you chose.

**If your editor still shows red:** reload the Maven project, and make sure annotation processing is enabled. In IntelliJ, `Settings > Build, Execution, Deployment > Compiler > Annotation Processors > Enable annotation processing`. If needed, mark `target/generated-sources/annotations` as a "Generated Sources Root".

### 10. Create the tables

jorm compares your entities with the last known state and writes the SQL that bridges the gap.

```bash
mvn compile jorm:dev -Djorm.name=init
```

Expected output:
```
[INFO] Wrote .../blog/migrations/0001_init.sql (1 change)
[INFO] Applied 0001_init
```

`jorm:dev` did two things: **migrate** (write the SQL file) and **apply** (run it against the database). Open `migrations/0001_init.sql` to see what it did:

```sql
CREATE TABLE "users" (
  "id" integer GENERATED BY DEFAULT AS IDENTITY,
  "email" varchar(255) NOT NULL,
  "name" varchar(255),
  "bio" varchar(500),
  "role" varchar(255) NOT NULL DEFAULT 'USER',
  "active" boolean NOT NULL DEFAULT true,
  "created_at" timestamptz NOT NULL DEFAULT now(),
  "updated_at" timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT "uq_users_email" UNIQUE ("email"),
  CONSTRAINT "pk_users" PRIMARY KEY ("id")
);
```

Check the database:
```bash
docker exec -it blog-pg psql -U postgres -d blog -c "\d users"
docker exec -it blog-pg psql -U postgres -d blog -c "select name, applied_at from _jorm_migrations"
```

The `migrations/` folder is part of your project. **Commit it with git**, including `snapshot.json`. More in [section 27](#27-changing-your-schema).

### 11. Build a first endpoint

Create `src/main/java/com/example/blog/user/UserController.java`:

```java
package com.example.blog.user;

import com.example.blog.db.JormClient;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/users")
public class UserController {
    private final JormClient db;

    public UserController(JormClient db) {   // Spring passes in the bean from JormConfig
        this.db = db;
    }

    public record CreateUserRequest(String email, String name) {}

    @PostMapping
    public UserRecord create(@RequestBody CreateUserRequest req) {
        return db.user().create(
            UserCreateInput.builder(req.email())
                .name(req.name())
                .build());
    }

    @GetMapping
    public List<UserRecord> list() {
        return db.user().findMany();
    }

    @GetMapping("/{id}")
    public UserRecord get(@PathVariable int id) {
        return db.user().findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such user"));
    }
}
```

`UserRecord` and `UserCreateInput` need no import because the controller is in the same package as the entity, which is where they were generated.

Run the app and try it:
```bash
mvn spring-boot:run
```
```bash
curl -X POST localhost:8080/users -H 'Content-Type: application/json' \
     -d '{"email":"ada@example.com","name":"Ada"}'
# {"id":1,"email":"ada@example.com","name":"Ada","role":"USER","active":true,
#  "createdAt":"2026-12-22T11:00:00.123456Z","updatedAt":"2026-12-22T11:00:00.123456Z"}

curl localhost:8080/users
curl localhost:8080/users/1
curl localhost:8080/users/99          # 404
```

You have a working API on a real database. Everything below builds on the same pattern: inject `JormClient db` and use `db.<entity>()`.

---

## Part 2: Using jorm

The examples assume a variable `db` of type `JormClient` (as in the controller above), and these entities, which you build up in sections 12 to 22:

- `User` (from section 8, plus `List<Post> posts`)
- `Post` (section 19)
- `Tag` and `PostTag` (section 21)

### 12. Defining entities

#### Annotations

| Annotation | Put it on | Meaning |
|---|---|---|
| `@Entity` | class | Marks a table. The class must be in a named package. |
| `@Table(name = "...", indexes = ...)` | class | Table name (default: snake_case of the class name, so `BlogPost` becomes `blog_post`) and composite indexes. |
| `@Id` | field | The primary key. Exactly one per entity. |
| `@GeneratedValue` | field | The database numbers it automatically. Only on `Integer` or `Long` ids. |
| `@Column(name = "...", length = n)` | field | Column name (default: snake_case of the field, so `createdAt` becomes `created_at`) and the length for text (default 255). |
| `@Unique` | field | Unique values only. Also generates `findByX`. |
| `@Nullable` | field | The column may be empty. Without it, a value is required. |
| `@Default("sql")` | field | A default written in SQL. The field becomes optional when creating rows. |
| `@UpdatedAt` | field | Set to the current time on every update. Implies a default of `now()`. |
| `@RenamedFrom("old")` | class or field | The previous database name. See [section 28](#28-renaming-tables-and-columns). |
| `@ManyToOne(onDelete = ...)` | field | A link to another entity (creates a foreign key column). |
| `@OneToMany(mappedBy = "...")` | field | The other end of that link, a `List`. |
| `@JoinColumn(name = "...")` | field | Names the foreign key column. |
| `@Index(name, fields, unique)` | inside `@Table` | A composite index or unique constraint. |

Fields that are `static` or `transient` are ignored. Primitive fields (`int`, `boolean`) can never be null.

#### Supported types

| Java type | Database type |
|---|---|
| `String` | `varchar(255)`, or `varchar(n)` with `@Column(length = n)` |
| `Integer` / `int` | `integer` |
| `Long` / `long` | `bigint` |
| `Short` / `short` | `smallint` |
| `Boolean` / `boolean` | `boolean` |
| `Double` / `double` | `double precision` |
| `Float` / `float` | `real` |
| `BigDecimal` | `numeric` |
| `Instant` | `timestamptz` (a moment in time, for example `createdAt`) |
| `LocalDate` | `date` |
| `LocalDateTime` | `timestamp` (no time zone) |
| `UUID` | `uuid` |
| any `enum` | `varchar(255)`, storing the constant's name (`ADMIN`) |

#### One entity using every type

```java
@Entity
public class Everything {
    @Id @GeneratedValue Long id;

    String text;
    @Column(length = 2000) String longText;
    Integer count;
    Long bigCount;
    Short tiny;
    Double ratio;
    Float smallRatio;
    BigDecimal price;
    Boolean flag;
    LocalDate day;
    LocalDateTime localMoment;
    Instant moment;
    UUID token;
    Role role;                 // an enum

    @Nullable String maybe;    // may be empty
    int primitive;             // primitives are always NOT NULL
}
```

#### Defaults

```java
@Default("now()")           Instant createdAt;       // current time
@Default("'USER'")          Role role;               // text defaults need inner quotes
@Default("0")               Integer loginCount;
@Default("true")            Boolean active;
@Default("gen_random_uuid()") UUID token;            // PostgreSQL 13 and newer
```
A field with a default is optional when creating rows.

#### Other kinds of ids

**UUID ids, generated by the database** (PostgreSQL 13 or newer):

```java
@Entity @Table(name = "sessions")
public class Session {
    @Id @Default("gen_random_uuid()")
    UUID id;

    String userEmail;

    @OneToMany(mappedBy = "session")
    List<SessionEvent> events;
}

@Entity @Table(name = "session_events")
public class SessionEvent {
    @Id @GeneratedValue
    Long id;                                   // this table uses a normal numbered id

    String type;

    @ManyToOne(onDelete = OnDelete.CASCADE)
    Session session;                           // creates a uuid column: session_id
}
```

```java
// the database makes the id
SessionRecord s = db.session().create(SessionCreateInput.builder("ada@example.com").build());
UUID id = s.id();

// or you make it yourself (the setter is optional because there is a default)
SessionRecord t = db.session().create(
    SessionCreateInput.builder("grace@example.com").id(UUID.randomUUID()).build());

// a row that points at a UUID row takes the UUID as a normal argument: (type, sessionId)
db.sessionEvent().create(SessionEventCreateInput.builder("login", id).build());

// everything else works the same as with numbers
Optional<SessionRecord> found = db.session().findById(id);
db.session().findMany(q -> q.where(w -> w.id().in(List.of(id, t.id()))));
db.session().findMany(q -> q.include(i -> i.events()));
```

The migration contains `"id" uuid NOT NULL DEFAULT gen_random_uuid()` and `"session_id" uuid NOT NULL`.

**Notes:**
- `@GeneratedValue` works only on `Integer` and `Long` ids. For UUIDs, use `@Default` as above.
- If you want no database default at all, write `@Id UUID id;`. Then you must pass the id as the first argument of `builder(...)`.
- On PostgreSQL 12 or older, `gen_random_uuid()` needs an extension. Create the file `migrations/0000_extensions.sql` by hand with `CREATE EXTENSION IF NOT EXISTS pgcrypto;`.
- On PostgreSQL 18 or newer, `@Default("uuidv7()")` gives ids that sort by creation time.
- Paging without `orderBy` sorts by the primary key. For UUIDs that is stable but not chronological, so add an explicit sort.

**Text ids you supply yourself:**

```java
@Entity @Table(name = "countries")
public class Country {
    @Id String code;           // "NG", "GB" ... required when creating
    String name;
}
// db.country().create(CountryCreateInput.builder("NG", "Nigeria").build());
// db.country().findById("NG");
```

### 13. Creating rows

```java
UserRecord ada = db.user().create(
    UserCreateInput.builder("ada@example.com")   // required fields go inside builder(...)
        .name("Ada")                              // optional fields are added with setters
        .bio("Mathematician")
        .role(Role.ADMIN)
        .build());

ada.id();          // 1  (made by the database)
ada.createdAt();   // set by the database default
```

**Required fields are checked by the compiler.** A field is required when it is not `@Nullable`, has no `@Default`, and is not a generated id. For `User`, only `email` is required, so `UserCreateInput.builder()` with no arguments does not compile.

You can call setters with `null` for optional fields; the column is then left to its default (or `NULL`).

Creating a row that belongs to another row passes the other row's id as a required argument:
```java
PostRecord post = db.post().create(
    PostCreateInput.builder("Hello world", ada.id())   // title, authorId
        .body("My first post")
        .published(true)
        .build());
```

`create` returns the new row, including everything the database filled in.

### 14. Reading rows

```java
// one row by primary key
Optional<UserRecord> a = db.user().findById(1);

// one row by any @Unique field: the method name is findBy + the field name
Optional<UserRecord> b = db.user().findByEmail("ada@example.com");

// the first row matching conditions
Optional<UserRecord> c = db.user().findFirst(q -> q
    .where(w -> w.role().eq(Role.ADMIN))
    .orderBy(o -> o.createdAt().asc()));

// several rows
List<UserRecord> all = db.user().findMany();
List<UserRecord> admins = db.user().findMany(q -> q.where(w -> w.role().eq(Role.ADMIN)));

// counting
long everyone = db.user().count();
long adminCount = db.user().count(w -> w.role().eq(Role.ADMIN));

// "does one exist?"
boolean taken = db.user().count(w -> w.email().eq("ada@example.com")) > 0;
```

Working with the `Optional` results:
```java
UserRecord user = db.user().findById(1).orElseThrow();                       // throws if missing
String email    = db.user().findById(1).map(UserRecord::email).orElse("?");  // with a fallback
db.user().findById(1).ifPresent(u -> System.out.println(u.name()));          // only if present
```

### 15. Filtering

All filters live inside `q.where(w -> ...)`. Conditions on different fields chain, and they are all **ANDed** (every condition must hold).

#### What each field type offers

| Field type | Filter methods |
|---|---|
| any | `eq`, `not`, `in`, `notIn`, `isNull`, `isNotNull` |
| numbers, dates, times, `UUID`, `BigDecimal` | the above, plus `gt`, `gte`, `lt`, `lte`, `between` |
| `String` | the above, plus `contains`, `startsWith`, `endsWith` |
| `Boolean` and enums | only `eq`, `not`, `in`, `notIn`, `isNull`, `isNotNull` |

#### Text
```java
db.user().findMany(q -> q.where(w -> w.email().eq("ada@example.com")));
db.user().findMany(q -> q.where(w -> w.email().contains("gmail")));        // anywhere
db.user().findMany(q -> q.where(w -> w.email().startsWith("ada")));
db.user().findMany(q -> q.where(w -> w.email().endsWith("@example.com")));
db.user().findMany(q -> q.where(w -> w.name().in(List.of("Ada", "Grace"))));
db.user().findMany(q -> q.where(w -> w.name().notIn(List.of("Ada"))));
db.user().findMany(q -> q.where(w -> w.name().not("Ada")));                // see note below
```
Text matching is case-sensitive, and characters like `%` and `_` in your input are treated as plain characters.

#### Case-insensitive text
```java
db.user().findMany(q -> q.where(w -> w.email().iContains("ADA")));      // matches ada, Ada, ADA
db.user().findMany(q -> q.where(w -> w.email().iStartsWith("ada")));
db.user().findMany(q -> q.where(w -> w.email().iEndsWith("@EXAMPLE.COM")));
db.user().findMany(q -> q.where(w -> w.email().iEq("Ada@Example.com")));   // whole value, ignoring case
```
These use PostgreSQL's `ILIKE`, which can't use an ordinary index. On large tables, add a trigram index by hand in a migration: `CREATE EXTENSION IF NOT EXISTS pg_trgm;` and `CREATE INDEX ... ON users USING gin (email gin_trgm_ops);`.

#### Missing values
```java
db.user().findMany(q -> q.where(w -> w.bio().isNull()));
db.user().findMany(q -> q.where(w -> w.bio().isNotNull()));
db.user().findMany(q -> q.where(w -> w.bio().eq(null)));   // same as isNull()
```

#### Numbers
```java
db.post().findMany(q -> q.where(w -> w.id().gt(10)));
db.post().findMany(q -> q.where(w -> w.id().gte(10)));
db.post().findMany(q -> q.where(w -> w.id().lt(10)));
db.post().findMany(q -> q.where(w -> w.id().lte(10)));
db.post().findMany(q -> q.where(w -> w.id().between(5, 20)));      // both ends included
db.post().findMany(q -> q.where(w -> w.id().in(List.of(1, 2, 3))));
```

#### Dates and times
```java
Instant weekAgo = Instant.now().minus(7, ChronoUnit.DAYS);
db.post().findMany(q -> q.where(w -> w.createdAt().gte(weekAgo)));
db.post().findMany(q -> q.where(w -> w.createdAt().between(from, to)));
```

#### True/false and enums
```java
db.post().findMany(q -> q.where(w -> w.published().eq(true)));
db.user().findMany(q -> q.where(w -> w.role().in(List.of(Role.ADMIN, Role.USER))));
```

#### Several conditions (AND)
```java
db.user().findMany(q -> q.where(w -> w
    .role().eq(Role.ADMIN)
    .active().eq(true)
    .email().endsWith("@company.com")));
```
Calling `where` more than once also ANDs the conditions.

#### OR and NOT
Each `or` branch is its own AND group, and `or` is true when at least one branch is true.

```java
// admin OR has no name
db.user().findMany(q -> q.where(w -> w
    .or(a -> a.role().eq(Role.ADMIN),
        a -> a.name().isNull())));

// (admin AND active) OR (company email)
db.user().findMany(q -> q.where(w -> w
    .or(a -> a.role().eq(Role.ADMIN).active().eq(true),
        a -> a.email().endsWith("@company.com"))));

// NOT: everyone except test accounts
db.user().findMany(q -> q.where(w -> w
    .not(n -> n.email().startsWith("test+"))));

// mixed: active company users who are not admins
db.user().findMany(q -> q.where(w -> w
    .active().eq(true)
    .email().endsWith("@company.com")
    .not(n -> n.role().eq(Role.ADMIN))));
```

#### Search forms: conditions that exist only sometimes
`where` accepts a block, so you can add conditions with plain `if` statements:

```java
public List<PostRecord> search(String text, Boolean published, Integer authorId) {
    return db.post().findMany(q -> q.where(w -> {
        if (text != null)      w.title().contains(text);
        if (published != null) w.published().eq(published);
        if (authorId != null)  w.authorId().eq(authorId);
    }));
}
```

#### Reusing a filter
```java
Consumer<PostWhere> publishedOnly = w -> w.published().eq(true);   // import java.util.function.Consumer

List<PostRecord> posts = db.post().findMany(q -> q.where(publishedOnly));
long howMany = db.post().count(publishedOnly);
```

**Notes on how filters behave:**

- `not("Ada")` is the SQL `<>`, so rows where `name` is empty are *not* returned. Add `.isNull()` inside an `or` if you want them.
- `in(emptyList)` matches nothing and `notIn(emptyList)` matches everything.
- For case-insensitive search, use [raw SQL](#25-raw-sql) with `ILIKE`.

### 16. Sorting, paging and selecting

#### Sorting
```java
db.post().findMany(q -> q.orderBy(o -> o.createdAt().desc()));

// several sort keys, in priority order
db.post().findMany(q -> q.orderBy(o -> o
    .published().desc()
    .createdAt().desc()
    .id().asc()));
```

#### Paging
```java
db.post().findMany(q -> q
    .orderBy(o -> o.id().asc())
    .skip(40)      // skip the first 40 rows
    .take(20));    // then take 20
```
If you page without sorting, jorm sorts by the primary key so pages stay stable. A full paging helper with a total:

```java
public record Page<T>(List<T> items, long total, int page, int size) {}

public Page<PostRecord> list(int page, int size) {
    Consumer<PostWhere> filter = w -> w.published().eq(true);

    long total = db.post().count(filter);
    List<PostRecord> items = db.post().findMany(q -> q
        .where(filter)
        .orderBy(o -> o.createdAt().desc())
        .skip(page * size)
        .take(size));

    return new Page<>(items, total, page, size);
}
```

#### Fetching only some columns
```java
List<UserRecord> slim = db.user().findMany(q -> q.select(s -> s.id().email()));

slim.get(0).email();   // "ada@example.com"
slim.get(0).name();    // null: you didn't select it, so it is not loaded
```
The primary key is always fetched. Because unselected fields are `null`, configure JSON output to skip nulls (see [section 6](#6-connect-jorm-to-the-project)).

### 17. Updating rows

```java
// change some fields; everything you don't mention is left alone
UserRecord updated = db.user().update(1, d -> d
    .name("Ada Lovelace")
    .bio("First programmer"));

// set a nullable column to empty
db.user().update(1, d -> d.bio(null));

// change an enum, a boolean, a foreign key
db.user().update(1, d -> d.role(Role.USER).active(false));
db.post().update(5, d -> d.authorId(2));
```
- `update` returns the new row, and throws `NotFoundException` if there is no row with that id.
- Setting a **required** field to `null` throws immediately: `email cannot be set to null`.
- You cannot change the primary key.
- `@UpdatedAt` fields are set automatically, and you cannot set them by hand.
- Calling `update` with no setters changes nothing and returns the current row.

#### Updating many rows
```java
// returns the number of rows changed
int n = db.user().updateMany(
    w -> w.email().startsWith("test+"),       // which rows
    d -> d.active(false));                     // what to change

// every row, written out on purpose
db.user().updateAll(d -> d.role(Role.USER));
```
`updateMany` refuses to run without a condition. To change everything you must say `updateAll`.

#### Counters
Adding to a number in the database, rather than reading and writing it back, is safe even when many requests hit at the same time:

```java
db.post().update(id, d -> d.incrementViews(1));     // views = views + 1
db.post().update(id, d -> d.decrementViews(3));
db.post().updateMany(w -> w.authorId().eq(1), d -> d.incrementViews(10));
db.account().update(id, d -> d.incrementBalance(new BigDecimal("12.50")));
```
`increment<Field>` and `decrement<Field>` exist for every **non-nullable** numeric field (`Integer`, `Long`, `Short`, `Double`, `Float`, `BigDecimal`). If you also set the same field normally in the same call, the last call wins.

### 18. Deleting rows

```java
UserRecord gone = db.user().delete(1);            // returns the deleted row; throws NotFoundException if missing

int removed = db.post().deleteMany(w -> w.published().eq(false));   // returns how many

db.post().deleteMany(w -> w
    .createdAt().lt(cutoff)
    .published().eq(false));

db.post().deleteAll();                             // every row, on purpose
```
`deleteMany` refuses to run without a condition.

What happens to related rows depends on `onDelete` ([section 19](#19-relations)): `CASCADE` removes them too, `RESTRICT` blocks the delete, `SET_NULL` clears the link.

### 19. Relations

A relation links rows in two tables, for example "a post has one author, and an author has many posts".

#### One-to-many: add `Post`, and a list on `User`

`src/main/java/com/example/blog/post/Post.java`:
```java
package com.example.blog.post;

import com.example.blog.user.User;
import dev.jorm.annotations.*;
import java.time.Instant;

@Entity
@Table(name = "posts")
public class Post {
    @Id @GeneratedValue
    Integer id;

    String title;

    @Nullable @Column(length = 5000)
    String body;

    @Default("false")
    Boolean published;

    @Default("now()")
    Instant createdAt;

    @UpdatedAt
    Instant updatedAt;

    @ManyToOne(onDelete = OnDelete.CASCADE)
    User author;
}
```
In `User.java`, add the other end of the link:
```java
import com.example.blog.post.Post;
import java.util.List;
// ...
    @OneToMany(mappedBy = "author")     // "author" is the field name in Post
    List<Post> posts;
```
Because `Post` is in another package and `User` uses `Post`, make both classes `public` (they already are).

Then `mvn compile jorm:dev -Djorm.name=add_posts`.

**What jorm creates for you.** You declare only `author`. jorm adds a database column `author_id` and exposes it as an ordinary field: `PostCreateInput.builder(title, authorId)`, `w.authorId()` in filters, `post.authorId()` on the record.

```java
PostRecord p = db.post().create(PostCreateInput.builder("Hello", ada.id()).build());
p.authorId();                                                   // 1

db.post().findMany(q -> q.where(w -> w.authorId().eq(ada.id())));   // all of Ada's posts
db.post().update(p.id(), d -> d.authorId(2));                       // move to another author
```

#### What happens when the other row is deleted

| `onDelete` | Effect |
|---|---|
| `OnDelete.RESTRICT` (default) | The delete fails with an error while rows still point at it |
| `OnDelete.CASCADE` | The rows pointing at it are deleted too |
| `OnDelete.SET_NULL` | The link is cleared (needs `@Nullable` on the relation) |

#### Optional relations
```java
@Nullable @ManyToOne(onDelete = OnDelete.SET_NULL)
User reviewer;                       // in Post: a post may have no reviewer

// in User, the other end (the name in mappedBy must match):
@OneToMany(mappedBy = "reviewer")
List<Post> reviewedPosts;
```
`PostCreateInput` no longer requires `reviewerId`, and `d.reviewerId(null)` clears it.

#### A table that points at itself
```java
@Entity @Table(name = "categories")
public class Category {
    @Id @GeneratedValue Integer id;
    String name;

    @Nullable @ManyToOne(onDelete = OnDelete.SET_NULL)
    Category parent;

    @OneToMany(mappedBy = "parent")
    List<Category> children;
}
```

### 20. Loading relations with include

By default a query returns only the row itself. Relation fields on the record are `null`, which means "not loaded". Ask for them with `include`:

```java
// a user with their posts
UserRecord ada = db.user().findById(1, q -> q
    .include(i -> i.posts())).orElseThrow();

ada.posts();            // List<PostRecord>, possibly empty
```

```java
// posts with their author
List<PostRecord> posts = db.post().findMany(q -> q.include(i -> i.author()));
posts.get(0).author().email();
```

```java
// without include, the relation is simply not loaded
db.user().findById(1).orElseThrow().posts();    // null
```

**`null` means "not loaded". `[]` means "loaded, and there are none".**

#### Filtering, sorting and nesting inside an include
```java
UserRecord u = db.user().findById(1, q -> q
    .include(i -> i.posts(p -> p                         // inside: the same options as a normal query
        .where(w -> w.published().eq(true))
        .orderBy(o -> o.createdAt().desc())
        .include(x -> x.author())))                       // load more relations, one level deeper
).orElseThrow();
```

#### Several relations at once
```java
db.user().findMany(q -> q.include(i -> i.posts().reviewedPosts()));
```

#### Fetching only some columns of the related rows
```java
db.user().findById(1, q -> q.include(i -> i.posts(p -> p.select(s -> s.id().title()))));
```

#### Making a copy of a record with a relation filled in
```java
UserRecord withPosts = user.withPosts(List.of(...));   // records are immutable, so this returns a copy
```

**How it performs.** Each included relation costs **one extra query**, no matter how many rows you loaded (it fetches all the related rows at once, and matches them up in memory). It never runs one query per row.

**Limits.** `take` and `skip` are not allowed inside an include, because a limit would apply to all parents together rather than to each one. If you need "latest 3 posts per user", fetch the users, and then query posts separately.

### 21. Many-to-many

For links like "posts have many tags, and tags have many posts", create a small entity for the link. It can also hold extra data.

`Tag.java` and `PostTag.java` in `com.example.blog.tag`:

```java
package com.example.blog.tag;

import com.example.blog.post.Post;   // not needed in Tag; used in PostTag
import dev.jorm.annotations.*;
import java.util.List;

@Entity @Table(name = "tags")
public class Tag {
    @Id @GeneratedValue Integer id;
    @Unique String name;

    @OneToMany(mappedBy = "tag")
    List<PostTag> postTags;
}
```
```java
package com.example.blog.tag;

import com.example.blog.post.Post;
import dev.jorm.annotations.*;

@Entity
@Table(name = "post_tags",
       indexes = @Index(name = "uq_post_tags_pair", fields = {"post", "tag"}, unique = true))
public class PostTag {
    @Id @GeneratedValue Integer id;

    @ManyToOne(onDelete = OnDelete.CASCADE) Post post;
    @ManyToOne(onDelete = OnDelete.CASCADE) Tag tag;
}
```
In `Post`, add `@OneToMany(mappedBy = "post") List<PostTag> postTags;` (import `com.example.blog.tag.PostTag`). The unique index stops the same tag being added to the same post twice.

#### Everyday operations
```java
TagRecord java = db.tag().create(TagCreateInput.builder("java").build());

// tag a post
db.postTag().create(PostTagCreateInput.builder(post.id(), java.id()).build());

// the tags of a post
PostRecord p = db.post().findById(post.id(), q -> q
    .include(i -> i.postTags(pt -> pt.include(x -> x.tag())))).orElseThrow();
List<String> names = p.postTags().stream().map(pt -> pt.tag().name()).toList();

// the posts that have a tag
List<PostTagRecord> links = db.postTag().findMany(q -> q
    .where(w -> w.tagId().eq(java.id()))
    .include(i -> i.post()));
List<PostRecord> posts = links.stream().map(PostTagRecord::post).toList();

// remove a tag from a post
db.postTag().deleteMany(w -> w.postId().eq(post.id()).tagId().eq(java.id()));

// replace all tags of a post, atomically
db.inTransaction(tx -> {
    tx.postTag().deleteMany(w -> w.postId().eq(post.id()));
    tx.postTag().createMany(tagIds.stream()
        .map(tagId -> PostTagCreateInput.builder(post.id(), tagId).build())
        .toList());
});
```

### 22. Indexes and uniqueness

```java
@Unique String email;                                  // one row per value, plus findByEmail(...)
```

Composite (several columns together):
```java
@Entity
@Table(name = "posts", indexes = {
    // speeds up "latest published posts"
    @Index(name = "ix_posts_published_created", fields = {"published", "createdAt"}),
    // no author may use the same title twice
    @Index(name = "uq_posts_author_title", fields = {"author", "title"}, unique = true)
})
public class Post { ... }
```
- `fields` are **Java field names**. For a relation, use the relation's name (`"author"`, not `"authorId"`).
- Index names must be unique across the whole database.
- Every foreign key column (such as `author_id`) is indexed automatically.

Handling a duplicate in code:
```java
try {
    db.user().create(UserCreateInput.builder(email).build());
} catch (JormException e) {
    if (e.getCause() instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
        // 23505 = unique violation: "that email is already registered"
    } else {
        throw e;
    }
}
```
Or avoid the exception by using an upsert ([section 24](#24-batch-insert-and-upsert)).

### 23. Transactions

A transaction makes several changes succeed or fail **together**.

```java
UserRecord ada = db.transaction(tx -> {
    UserRecord u = tx.user().create(UserCreateInput.builder("ada@example.com").build());
    tx.post().create(PostCreateInput.builder("Welcome", u.id()).build());
    return u;                                       // commit; the value is returned to you
});
```

If anything inside throws, **everything** done inside is undone:
```java
try {
    db.inTransaction(tx -> {                        // inTransaction: no return value
        tx.user().create(UserCreateInput.builder("a@example.com").build());
        throw new IllegalStateException("boom");   // the user above is NOT saved
    });
} catch (IllegalStateException e) { ... }
```
A database error rolls back too (for example, a duplicate email on the second insert undoes the first).

**Rules:**
- Use the `tx` object inside the lambda, never the outer `db`.
- Don't pass `tx` to another thread or keep it after the lambda ends.
- Calling `tx.transaction(...)` again inside just joins the same transaction (no savepoints).
- Reading inside a transaction sees your own uncommitted changes. Outside code does not see them until commit.

In a Spring service:
```java
@Service
public class SignupService {
    private final JormClient db;

    public SignupService(JormClient db) { this.db = db; }

    public UserRecord signUp(String email, String name) {
        return db.transaction(tx -> {
            UserRecord user = tx.user().create(UserCreateInput.builder(email).name(name).build());
            tx.post().create(PostCreateInput.builder("Welcome, " + name, user.id()).published(true).build());
            return user;
        });
    }
}
```
Use jorm's `db.transaction` rather than Spring's `@Transactional` for jorm calls. Mixing both is possible with extra setup, but isn't needed.

### 24. Batch insert and upsert

#### Insert many rows at once
```java
List<UserRecord> created = db.user().createMany(List.of(
    UserCreateInput.builder("a@example.com").build(),
    UserCreateInput.builder("b@example.com").build(),
    UserCreateInput.builder("c@example.com").build()));
```
It runs in one transaction: if one row fails, none are saved. It returns the rows in order.

#### Insert, or update if it already exists (upsert)
A method `upsertBy<Field>` exists for every `@Unique` field:
```java
UserRecord u = db.user().upsertByEmail(
    UserCreateInput.builder("ada@example.com").name("Ada").build(),   // used if the email is new
    c -> c.name("Ada (seen again)"));                                  // applied if the email exists
```
- New email: the row is inserted using the first argument.
- Existing email: the second argument is applied to the existing row.
- If the second argument changes nothing (`c -> {}`), the existing row is simply returned.

#### Automatic update timestamps
```java
@UpdatedAt
Instant updatedAt;
```
It is set when the row is created, and refreshed on every `update`, `updateMany`, `updateAll` and upsert conflict. You never set it yourself.

### 25. Raw SQL

When the generated API doesn't cover something, run SQL yourself through `db.db()`:

```java
// rows mapped to records
List<UserRecord> recent = db.db().query(
    "SELECT * FROM users WHERE created_at > now() - interval '1 day'",
    List.of(),                         // parameters, in order
    UserDelegate::fromRow);            // turns each row into a UserRecord

// parameters: always use ? and pass values separately (never build SQL by joining strings)
List<UserRecord> found = db.db().query(
    "SELECT * FROM users WHERE email ILIKE ?",      // ILIKE is a case-insensitive match
    List.<Object>of("%ADA%"),
    UserDelegate::fromRow);

// custom results (totals, reports)
record RoleCount(String role, long total) {}
List<RoleCount> counts = db.db().query(
    "SELECT role, COUNT(*) AS total FROM users GROUP BY role",
    List.of(),
    rs -> new RoleCount(rs.getString("role"), rs.getLong("total")));

// writing: returns how many rows were affected
int n = db.db().execute("UPDATE users SET active = false WHERE last_login < ?",
                        List.<Object>of(cutoff));
```
Use `List.<Object>of(...)` when you pass values. Inside a transaction, use `tx.db()`.

### 26. Errors

| Exception | When it happens |
|---|---|
| `NotFoundException` | `update(id, ...)` or `delete(id)` when no such row exists |
| `JormException` | A database error (the message includes the SQL, and `getCause()` is the `SQLException`), or a guard such as `deleteMany` with no condition |
| `NullPointerException` | Setting a required field to `null`, or leaving out a required builder argument value |
| `IllegalArgumentException` | A negative `take` or `skip`, or a database value that isn't a valid enum constant |

Mistakes in your entities (wrong annotation use, missing fields) are **compile errors** starting with `jorm:`, and they point at the exact field.

Useful PostgreSQL error codes (`sql.getSQLState()`):

| Code | Meaning |
|---|---|
| `23505` | Unique violation (duplicate email) |
| `23503` | Foreign key violation (missing parent, or a row still referenced) |
| `23502` | A required column was empty |

Turning errors into HTTP responses is shown in [section 29](#29-rest-api-patterns).

---

## Part 3: Working on a real project

### 27. Changing your schema

The loop, every time:

1. Edit an entity.
2. `mvn compile jorm:migrate -Djorm.name=what_changed` and **read the generated SQL** in `migrations/`. Lines starting with `-- WARNING` need attention.
3. `mvn jorm:apply` to run it. (`mvn compile jorm:dev -Djorm.name=...` does steps 2 and 3 together. Use the two-step form for anything risky.)
4. Check the state any time with mvn jorm:status: it lists each migration as applied, PENDING, EDITED or MISSING, and fails if any are edited or missing.
5. Commit the entity change **and** the `migrations/` folder (including `snapshot.json`) together.

#### Recipes

| You want to | Change the entity | The SQL you will see |
|---|---|---|
| Add an optional column | `@Nullable String phone;` | `ALTER TABLE "users" ADD COLUMN "phone" varchar(255);` |
| Add a required column | `@Default("'NG'") String country;` | `ALTER TABLE "users" ADD COLUMN "country" varchar(255) NOT NULL DEFAULT 'NG';` |
| Add a required column with no default | `String country;` | A `-- WARNING`, and it fails if the table already has rows. Add a `@Default` instead. |
| Make a column optional | add `@Nullable` | `ALTER TABLE "users" ALTER COLUMN "name" DROP NOT NULL;` |
| Make a column required | remove `@Nullable` | A `-- WARNING`, then `... SET NOT NULL;`. Fails if any row is empty there. |
| Change length or type | `@Column(length = 1000)` | A `-- WARNING`, then `ALTER ... TYPE varchar(1000) USING ...` |
| Add or remove a default | add or remove `@Default` | `... SET DEFAULT ...` or `... DROP DEFAULT` |
| Make a column unique | add `@Unique` | `ADD CONSTRAINT "uq_users_name" UNIQUE ("name")`. Fails if duplicates exist. |
| Add an index | `@Table(indexes = @Index(...))` | `CREATE INDEX "ix_..." ON "posts" ("published", "created_at");` |
| Add a relation | `@ManyToOne` field | New column, foreign key constraint and index |
| Remove a column | delete the field | A `-- WARNING`, then `DROP COLUMN`. **The data is gone.** |
| Remove a table | delete the entity | A `-- WARNING`, then `DROP TABLE`. **The data is gone.** |
| Rename something | [section 28](#28-renaming-tables-and-columns) | |
| Allow very long text | `@Text String body;` | A `-- WARNING`, then `ALTER ... TYPE text USING ...` |

#### Rules
- **Never edit a migration that has been applied.** jorm remembers a checksum and refuses to continue. To fix a mistake, make a new migration.
- **You may edit a migration that has not been applied yet.**
- **Made a mistake before applying?** Undo it with git: `git checkout -- migrations/snapshot.json`, delete the new `.sql` file, fix your entity, and run `migrate` again.
- Adding a required foreign key to a table that already has rows has the same "NOT NULL with no default" problem. Make the relation `@Nullable` first.
- **Working in a team:** if two branches both add migrations, merge, then delete *your* new `.sql` file, restore `snapshot.json` from the merged branch, and run `migrate` again. Two migrations with the same number would conflict.

### 28. Renaming tables and columns

If you simply rename a field, jorm sees "one column removed, one added", which **deletes the data**. Tell jorm it is a rename:

```java
@RenamedFrom("body")            // the old DATABASE column name
@Nullable @Column(length = 5000)
String content;                 // was "body"
```
Migration: `ALTER TABLE "posts" RENAME COLUMN "body" TO "content";`

Renaming a table:
```java
@Entity
@Table(name = "articles")
@RenamedFrom("posts")
public class Post { ... }
```
Migration: `ALTER TABLE "posts" RENAME TO "articles";`, plus renames of its constraints and indexes.

- The hint is used only once, when the old name exists in the last snapshot. You can delete it afterwards or leave it.
- If jorm sees a column dropped and another with the same type added in the same table, it **stops and refuses** to write the migration until you add `@RenamedFrom`. Use `-Djorm.acceptDrops=true` if the drop really is what you want.
- Renaming a Java field changes its default column name. To keep the old column, write `@Column(name = "old_name")`.
- For relation fields, keep the old column with `@JoinColumn(name = "author_id")`. `@RenamedFrom` doesn't work on them.

### 29. REST API patterns

#### Do not expose everything
A `UserRecord` contains every column. Often you want a smaller response:

```java
public record UserResponse(Integer id, String email, String name) {
    static UserResponse of(UserRecord u) { return new UserResponse(u.id(), u.email(), u.name()); }
}

@GetMapping("/{id}")
public UserResponse get(@PathVariable int id) {
    return db.user().findById(id).map(UserResponse::of)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
}
```

#### Create and partial update
```java
public record CreateUserRequest(String email, String name) {}
public record UpdateUserRequest(String name, String bio) {}   // null means "leave alone"

@PostMapping
@ResponseStatus(HttpStatus.CREATED)
public UserResponse create(@RequestBody CreateUserRequest req) {
    return UserResponse.of(db.user().create(
        UserCreateInput.builder(req.email()).name(req.name()).build()));
}

@PatchMapping("/{id}")
public UserResponse update(@PathVariable int id, @RequestBody UpdateUserRequest req) {
    return UserResponse.of(db.user().update(id, d -> {
        if (req.name() != null) d.name(req.name());
        if (req.bio() != null)  d.bio(req.bio());
    }));
}

@DeleteMapping("/{id}")
@ResponseStatus(HttpStatus.NO_CONTENT)
public void delete(@PathVariable int id) {
    db.user().delete(id);
}
```
With this design a client cannot clear a field by sending `null`. If you need that, add an explicit flag, such as `clearBio`.

#### Validating input (optional)
Add `spring-boot-starter-validation` to the dependencies, then:
```java
public record CreateUserRequest(@NotBlank @Email String email, String name) {}

@PostMapping
public UserResponse create(@Valid @RequestBody CreateUserRequest req) { ... }
```

#### Search with paging
```java
@GetMapping("/posts")
public Page<PostRecord> search(@RequestParam(required = false) String q,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "20") int size) {
    Consumer<PostWhere> filter = w -> {
        w.published().eq(true);
        if (q != null && !q.isBlank()) w.title().contains(q);
    };
    long total = db.post().count(filter);
    List<PostRecord> items = db.post().findMany(query -> query
        .where(filter)
        .orderBy(o -> o.createdAt().desc())
        .skip(page * size).take(size)
        .include(i -> i.author()));
    return new Page<>(items, total, page, size);
}
```

#### One place for error responses
```java
package com.example.blog.config;

import dev.jorm.runtime.JormException;
import dev.jorm.runtime.NotFoundException;
import java.sql.SQLException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiErrors {

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<Map<String, String>> notFound(NotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(JormException.class)
    ResponseEntity<Map<String, String>> database(JormException e) {
        if (e.getCause() instanceof SQLException sql) {
            String state = sql.getSQLState();
            if ("23505".equals(state)) return error(HttpStatus.CONFLICT, "That value already exists");
            if ("23503".equals(state)) return error(HttpStatus.CONFLICT, "Related data is missing or still in use");
            if ("23502".equals(state)) return error(HttpStatus.BAD_REQUEST, "A required value is missing");
        }
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Database error");
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
```
Spring picks the most specific handler, so `NotFoundException` goes to the first method.

### 30. Project layout

Organise by feature. Each folder holds an entity, its controller and its service, and jorm generates its classes next to them.

```
src/main/java/com/example/blog/
├── BlogApplication.java
├── config/
│   ├── JormConfig.java
│   └── ApiErrors.java
├── user/
│   ├── Role.java
│   ├── User.java            (entity)
│   ├── UserController.java
│   └── SignupService.java
├── post/
│   ├── Post.java            (entity)
│   └── PostController.java
└── tag/
    ├── Tag.java             (entity)
    └── PostTag.java         (entity)
```
Rules:
- All entities must be in **one Maven module** (a normal Spring Boot project is one module).
- Entity names must be unique across the whole project, because every entity becomes `db.<name>()`.
- Don't hand-write classes with generated names in the same package (`UserRecord`, `UserQuery`, `UserWhere`, ...).
- Make entities and enums `public` if other packages use them.
- There is exactly one `migrations/` folder per project, in the project root.

### 31. Testing

Test against a real PostgreSQL in Docker (Testcontainers). Applying your real `migrations/` folder also proves that they work on an empty database.

Add to `pom.xml`:
```xml
<dependency>
  <groupId>org.testcontainers</groupId><artifactId>postgresql</artifactId><scope>test</scope>
</dependency>
<dependency>
  <groupId>org.testcontainers</groupId><artifactId>junit-jupiter</artifactId><scope>test</scope>
</dependency>
<dependency>
  <groupId>dev.jorm</groupId><artifactId>jorm-schema</artifactId>
  <version>0.1.0-SNAPSHOT</version><scope>test</scope>
</dependency>
```
(Spring Boot manages the Testcontainers version. If your version uses Testcontainers 2.x, the artifacts are named `testcontainers-postgresql` and `testcontainers-junit-jupiter`.)

`src/test/java/com/example/blog/user/UserTests.java`:
```java
package com.example.blog.user;

import static org.junit.jupiter.api.Assertions.*;

import com.example.blog.db.JormClient;
import dev.jorm.schema.Migrator;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class UserTests {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");

    static JormClient db;

    @BeforeAll
    static void setUp() throws Exception {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(PG.getJdbcUrl());
        ds.setUser(PG.getUsername());
        ds.setPassword(PG.getPassword());
        new Migrator(ds).apply(Path.of("migrations"));   // your real migrations
        db = new JormClient(ds);
    }

    @Test
    void createAndFind() {
        UserRecord u = db.user().create(UserCreateInput.builder("t-" + System.nanoTime() + "@x.com").build());
        assertEquals(u.email(), db.user().findById(u.id()).orElseThrow().email());
        assertEquals(Role.USER, u.role());        // the database default
    }
}
```
Run with `mvn test`. Make each test use unique data (as above) so tests don't affect each other. When you must clean up, delete children before parents, or rely on `CASCADE`.

### 32. Deploying

- **Run migrations as a deployment step, before starting the new version:**
  ```bash
  mvn jorm:apply -Djorm.url=jdbc:postgresql://prod-host:5432/blog \
                 -Djorm.user=blog_app -Djorm.password="$DB_PASSWORD"
  ```
  Run it from a checkout of your project (for example in your CI pipeline), because it reads the `migrations/` folder.
- jorm does **not** migrate automatically when your app starts. For local development you may add a runner that calls `new Migrator(dataSource).apply(Path.of("migrations"))` (add `jorm-schema` as a dependency), but don't rely on that in production.
- **Back up the database before applying migrations that drop or change columns.**
- Use environment variables for credentials, never commit passwords. In Spring: `spring.datasource.password=${DB_PASSWORD}`.
- Connection pooling is handled by Spring Boot (HikariCP). Tune it with `spring.datasource.hikari.maximum-pool-size=10`.
- Only one migration runner can work at a time, because jorm holds a database lock. A second one waits.

### 33. Cheat sheet

| Task | Code |
|---|---|
| Insert | `db.user().create(UserCreateInput.builder(email).name(n).build())` |
| Insert many | `db.user().createMany(list)` |
| Insert or update | `db.user().upsertByEmail(input, c -> c.name(n))` |
| By id | `db.user().findById(id)` (Optional) |
| By unique field | `db.user().findByEmail(e)` (Optional) |
| First match | `db.user().findFirst(q -> q.where(...))` |
| All matches | `db.user().findMany(q -> q.where(...))` |
| Count | `db.user().count(w -> ...)` |
| Filter | `w.field().eq / not / in / notIn / isNull / isNotNull` |
| Filter (ordered types) | `w.field().gt / gte / lt / lte / between` |
| Filter (text) | `w.field().contains / startsWith / endsWith` |
| OR / NOT | `w.or(a -> ..., a -> ...)` / `w.not(n -> ...)` |
| Sort | `q.orderBy(o -> o.field().asc().other().desc())` |
| Page | `q.skip(n).take(m)` |
| Some columns | `q.select(s -> s.id().email())` |
| Load relations | `q.include(i -> i.posts(p -> p.where(...)))` |
| Update one | `db.user().update(id, d -> d.name("x"))` |
| Update many | `db.user().updateMany(w -> ..., d -> ...)` / `updateAll(d -> ...)` |
| Delete one | `db.user().delete(id)` |
| Delete many | `db.user().deleteMany(w -> ...)` / `deleteAll()` |
| Transaction | `db.transaction(tx -> { ...; return x; })` / `db.inTransaction(tx -> { ... })` |
| Raw read | `db.db().query(sql, List.<Object>of(...), UserDelegate::fromRow)` |
| Raw write | `db.db().execute(sql, List.<Object>of(...))` |
| New migration and apply | `mvn compile jorm:dev -Djorm.name=...` |
| Only write the SQL | `mvn compile jorm:migrate -Djorm.name=...` |
| Only apply | `mvn jorm:apply` |
| Case-insensitive match | `w.email().iContains("x")` / `iStartsWith` / `iEndsWith` / `iEq` |
| Counter | `db.post().update(id, d -> d.incrementViews(1))` / `decrementViews` |
| Migration state | `mvn jorm:status` |

### 34. Limits

- PostgreSQL only (12 or newer; `gen_random_uuid()` defaults need 13 or newer).
- All entities in one Maven module.
- One primary key column per entity (no composite primary keys).
- No implicit many-to-many or one-to-one relations. Use a join entity ([section 21](#21-many-to-many)).
- No filtering by related rows (`w.author().email()...`), and no relation counts. Query the related table directly.
- No `take`/`skip` per parent inside `include`.
- An `include` binds one parameter per parent row, so loading relations for more than about 32,000 parents in one query fails. Page your queries.
- Enums are stored as text with no database-level check. A value that isn't a valid constant makes reads fail.
- jorm doesn't pool connections. Use the pooled `DataSource` your framework provides.
- Migrations are not applied automatically at startup.
- The differ can't change a primary key or toggle `@GeneratedValue` on an existing column.
- Changing the type of a column that other tables reference with a foreign key fails when applied. Drop the relation, migrate, and add it back.
- Constraint and index names longer than 63 characters are rejected by PostgreSQL.

### 35. Troubleshooting

| Symptom | Cause and fix |
|---|---|
| `package ...db does not exist`, or `cannot find symbol UserRecord`, on a clean build | The annotation processor didn't run. Use `annotationProcessorPaths` exactly as in [section 6](#6-connect-jorm-to-the-project), and run `mvn clean compile` from the project root. |
| Editor shows red for generated classes, but Maven compiles | Reload the Maven project, enable annotation processing, and mark `target/generated-sources/annotations` as a generated sources root. |
| `No plugin found for prefix 'jorm'` | The plugin isn't declared in your `pom.xml`, or jorm isn't installed. Check section 6, run `mvn clean install -DskipTests` in the jorm folder, or add the `pluginGroup` from [section 4](#4-install-jorm-on-your-machine). You can always use the long form: `mvn compile dev.jorm:jorm-maven-plugin:0.1.0-SNAPSHOT:dev -Djorm.name=...` |
| `WARNING: sun.misc.Unsafe ...` when running Maven | Harmless. It comes from Maven itself on new JDKs. |
| A `jorm: ...` compile error | A problem in your entity. The message names the field and says what to change. |
| `invalid target release: 17` | Your JDK is older than 17. Install a newer one. |
| `no snapshot at ...` | Compile first: `mvn compile jorm:migrate ...`. |
| `relation "users" does not exist` when running the app | Tables weren't created. Run `mvn jorm:apply`, and check the datasource URL points at the same database. |
| `column "x" does not exist` | You changed an entity but didn't migrate. Run `mvn compile jorm:dev -Djorm.name=...`. |
| `Migration X was edited after it was applied` | Restore the file with `git checkout -- migrations/`, then make a new migration for your change. |
| `-- WARNING: ... NOT NULL with no default` and the apply fails | The table already has rows. Add a `@Default(...)`, or make the field `@Nullable`. |
| `nothing written ... looks like a rename` | Add `@RenamedFrom("old_column")`, or use `-Djorm.acceptDrops=true` if you really want to drop the column. |
| `take/skip are not supported inside include` | Move paging to the outer query. |
| `deleteMany needs at least one condition` | Add a condition, or use `deleteAll()` if you mean every row. |
| A field is unexpectedly `null` in a result | You used `select`, or didn't `include` that relation. |
| `Failed to determine a suitable driver class` | The `spring.datasource.*` properties are missing or wrong. |
| Port 5432 already in use | Another PostgreSQL is running. Use `-p 5434:5432` in `docker run` and change the port in the URLs. |

---

## License

See `LICENSE`.