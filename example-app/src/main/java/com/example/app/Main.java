package com.example.app;

import dev.jorm.runtime.JormException;
import jorm.generated.JormClient;
import org.postgresql.ds.PGSimpleDataSource;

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

        db.user().delete(ada.id());   // cascades to the post
    }
}