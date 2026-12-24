// example-app/src/test/java/com/example/app/JormIntegrationTest.java
package com.example.app;

import dev.jorm.runtime.NotFoundException;
import dev.jorm.schema.MigrationStatus;
import dev.jorm.schema.Migrator;
import jorm.generated.JormClient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class JormIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:17");

    static JormClient db;
    static PGSimpleDataSource ds;

    @BeforeAll
    static void migrateAndConnect() throws Exception {
        ds = new PGSimpleDataSource();
        ds.setUrl(PG.getJdbcUrl());
        ds.setUser(PG.getUsername());
        ds.setPassword(PG.getPassword());
        new Migrator(ds).apply(Path.of("migrations"));   // tests run in example-app/, migrations are one level up
        db = new JormClient(ds);
    }

    private static String unique(String prefix) { return prefix + "-" + System.nanoTime() + "@example.com"; }

    @Test
    void createAndFindByIdAndByEmail() {
        String email = unique("find");
        UserRecord created = db.user().create(UserCreateInput.builder(email).name("Ada").build());

        assertEquals(email, db.user().findById(created.id()).orElseThrow().email());
        assertEquals(created.id(), db.user().findByEmail(email).orElseThrow().id());
        assertEquals(User.Role.USER, created.role());   // enum default comes from the database
    }

    @Test
    void updateWritesOnlyTouchedFields() {
        UserRecord u = db.user().create(UserCreateInput.builder(unique("upd")).name("Before").build());

        UserRecord after = db.user().update(u.id(), d -> d.name(null));

        assertNull(after.name());
        assertEquals(u.email(), after.email());
    }

    @Test
    void filterOrderAndPage() {
        String prefix = "page" + System.nanoTime();
        for (String n : List.of("a", "b", "c")) {
            db.user().create(UserCreateInput.builder(prefix + "-" + n + "@example.com").build());
        }

        List<UserRecord> page = db.user().findMany(q -> q
            .where(w -> w.email().startsWith(prefix))
            .orderBy(o -> o.email().desc())
            .take(2));

        assertEquals(2, page.size());
        assertTrue(page.get(0).email().startsWith(prefix + "-c"));
    }

    @Test
    void orAndNot() {
        String prefix = "logic" + System.nanoTime();
        db.user().create(UserCreateInput.builder(prefix + "-1@example.com").role(User.Role.ADMIN).build());
        db.user().create(UserCreateInput.builder(prefix + "-2@example.com").name("Named").build());
        db.user().create(UserCreateInput.builder(prefix + "-3@example.com").name("Named").build());

        long adminOrUnnamed = db.user().count(w -> w.email().startsWith(prefix)
            .or(a -> a.role().eq(User.Role.ADMIN), a -> a.name().isNull()));
        long notAdmin = db.user().count(w -> w.email().startsWith(prefix)
            .not(n -> n.role().eq(User.Role.ADMIN)));

        assertEquals(1, adminOrUnnamed);   // only user 1: admin, and unnamed
        assertEquals(2, notAdmin);
    }

    @Test
    void includeLoadsRelations() {
        UserRecord u = db.user().create(UserCreateInput.builder(unique("inc")).build());
        db.post().create(PostCreateInput.builder("one", u.id()).build());
        db.post().create(PostCreateInput.builder("two", u.id()).build());

        assertNull(db.user().findById(u.id()).orElseThrow().posts());   // not loaded
        UserRecord loaded = db.user().findById(u.id(), q -> q.include(i -> i.posts())).orElseThrow();
        assertEquals(2, loaded.posts().size());
    }

    @Test
    void transactionRollsBackOnException() {
        String email = unique("rb");

        assertThrows(IllegalStateException.class, () -> db.inTransaction(tx -> {
            tx.user().create(UserCreateInput.builder(email).build());
            throw new IllegalStateException("boom");
        }));

        assertTrue(db.user().findByEmail(email).isEmpty());
    }

    @Test
    void deletingAMissingRowThrowsNotFound() {
        assertThrows(NotFoundException.class, () -> db.user().delete(-1));
    }

    @Test
    void atomicIncrement() {
        UserRecord u = db.user().create(UserCreateInput.builder(unique("counter")).build());
        PostRecord p = db.post().create(PostCreateInput.builder("counter", u.id()).build());

        db.post().update(p.id(), d -> d.incrementViews(1));
        db.post().update(p.id(), d -> d.incrementViews(5).title("renamed"));
        PostRecord after = db.post().update(p.id(), d -> d.decrementViews(2));

        assertEquals(4, after.views());
        assertEquals("renamed", after.title());
    }

    @Test
    void caseInsensitiveSearch() {
        String tag = "Ci" + System.nanoTime();
        db.user().create(UserCreateInput.builder(tag + "@Example.com").build());

        assertEquals(1, db.user().count(w -> w.email().iContains(tag.toUpperCase())));
        assertEquals(0, db.user().count(w -> w.email().contains(tag.toUpperCase())));   // case-sensitive: no match
        assertEquals(1, db.user().count(w -> w.email().iEq(tag + "@EXAMPLE.COM")));
    }

    @Test
    void textColumnHoldsLongContent() {
        UserRecord u = db.user().create(UserCreateInput.builder(unique("long")).build());
        String big = "x".repeat(100_000);

        PostRecord p = db.post().create(PostCreateInput.builder("long", u.id()).body(big).build());

        assertEquals(100_000, db.post().findById(p.id()).orElseThrow().body().length());
    }

    @Test
    void statusShowsEverythingApplied() throws Exception {
        List<MigrationStatus.Entry> entries = MigrationStatus.check(ds, Path.of("migrations"));
        assertFalse(entries.isEmpty());
        assertTrue(entries.stream().allMatch(e -> e.state() == MigrationStatus.State.APPLIED));
    }
}