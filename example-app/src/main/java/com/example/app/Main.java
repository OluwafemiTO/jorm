package com.example.app;

import dev.jorm.runtime.JormException;
import jorm.generated.JormClient;
import org.postgresql.ds.PGSimpleDataSource;

import java.util.List;

public class Main {
    public static void main(String[] args) {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl("jdbc:postgresql://localhost:5434/jorm");
        ds.setUser("postgres");
        ds.setPassword("postgres");
        JormClient db = new JormClient(ds);

        String tag = "tx" + System.currentTimeMillis();

        // commit: the user and the post are saved together
        UserRecord ada = db.transaction(tx -> {
            UserRecord u = tx.user().create(UserCreateInput.builder(tag + "-a@example.com").name("Ada").build());
            tx.post().create(PostCreateInput.builder("Written in a transaction", u.id()).build());
            return u;
        });
        System.out.println("committed: user " + ada.id() + " with "
            + db.post().count(w -> w.authorId().eq(ada.id())) + " post(s)");

        // rollback on any exception
        String ghost = tag + "-ghost@example.com";
        try {
            db.inTransaction(tx -> {
                tx.user().create(UserCreateInput.builder(ghost).name("Ghost").build());
                throw new IllegalStateException("something went wrong");
            });
        } catch (IllegalStateException e) {
            System.out.println("caught: " + e.getMessage());
        }
        System.out.println("ghost exists after rollback? " + db.user().findByEmail(ghost).isPresent());

        // a database error rolls back too: the second insert violates the unique email
        String second = tag + "-b@example.com";
        try {
            db.inTransaction(tx -> {
                tx.user().create(UserCreateInput.builder(second).build());
                tx.user().create(UserCreateInput.builder(tag + "-a@example.com").build());
            });
        } catch (JormException e) {
            System.out.println("db error, so rolled back");
        }
        System.out.println("second exists after failed tx? " + db.user().findByEmail(second).isPresent());

        // enums: stored as text, filtered with equality
        UserRecord admin = db.user().create(
            UserCreateInput.builder(tag + "-admin@example.com").role(User.Role.ADMIN).build());
        UserRecord plain = db.user().create(UserCreateInput.builder(tag + "-plain@example.com").build());
        System.out.println(admin.role() + " / " + plain.role());                      // ADMIN / USER

        System.out.println("admins: " + db.user().count(w -> w.email().startsWith(tag).role().eq(User.Role.ADMIN)));
        db.user().update(plain.id(), d -> d.role(User.Role.ADMIN));
        System.out.println("admins now: " + db.user().count(w -> w.email().startsWith(tag).role().in(List.of(User.Role.ADMIN))));

        System.out.println("admin or unnamed: " + db.user().count(w -> w.email().startsWith(tag)
            .or(a -> a.role().eq(User.Role.ADMIN), a -> a.name().isNull())));
        System.out.println("not admin: " + db.user().count(w -> w.email().startsWith(tag)
            .not(n -> n.role().eq(User.Role.ADMIN))));

        db.user().findMany(q -> q.where(w -> w.email().startsWith(tag)).select(s -> s.id().email()))
            .forEach(u -> System.out.println(u));   // name=null, role=null, ...

        UserRecord author = db.user().create(UserCreateInput.builder(tag + "-tagger@example.com").build());
        PostRecord post = db.post().create(PostCreateInput.builder("Tagged", author.id()).build());
        TagRecord java = db.tag().create(TagCreateInput.builder("java-" + tag).build());
        db.postTag().create(PostTagCreateInput.builder(post.id(), java.id()).build());

        PostRecord loaded = db.post().findById(post.id(), q -> q
            .include(i -> i.postTags(pt -> pt.include(x -> x.tag())))).orElseThrow();
        loaded.postTags().forEach(pt -> System.out.println("tag: " + pt.tag().name()));

        try {
            db.postTag().create(PostTagCreateInput.builder(post.id(), java.id()).build());   // same pair again
        } catch (JormException e) {
            System.out.println("duplicate link rejected");
        }

        List<UserRecord> many = db.user().createMany(List.of(
            UserCreateInput.builder(tag + "-m1@example.com").build(),
            UserCreateInput.builder(tag + "-m2@example.com").build()));
        System.out.println("createMany: " + many.size());

        UserRecord existing = db.user().upsertByEmail(
            UserCreateInput.builder(tag + "-m1@example.com").name("First").build(),
            c -> c.name("Updated on conflict"));
        System.out.println("conflict branch: " + existing.name());          // Updated on conflict

        UserRecord fresh = db.user().upsertByEmail(
            UserCreateInput.builder(tag + "-fresh@example.com").name("Fresh").build(),
            c -> c.name("not used"));
        System.out.println("insert branch: " + fresh.name());               // Fresh

        // cleanup
        db.user().delete(ada.id());   // cascades to the post
        db.user().deleteMany(w -> w.email().startsWith(tag));
    }
}