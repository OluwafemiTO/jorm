package com.example.app;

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

        String tag = "rel" + System.currentTimeMillis();
        UserRecord ada = db.user().create(UserCreateInput.builder(tag + "@example.com").name("Ada").build());
        db.post().create(PostCreateInput.builder("Hello", ada.id()).build());
        db.post().create(PostCreateInput.builder("Second post", ada.id()).body("More text").build());

        // not included, so the relation is null ("not loaded")
        System.out.println("no include: " + db.user().findById(ada.id()).orElseThrow().posts());

        // one-to-many with a filtered, ordered, nested include
        UserRecord withPosts = db.user().findById(ada.id(), q -> q
            .include(i -> i.posts(p -> p
                .orderBy(o -> o.id().desc())
                .include(x -> x.author()))))
            .orElseThrow();
        withPosts.posts().forEach(p ->
            System.out.println("post: " + p.title() + " by " + p.author().name()));

        // many-to-one
        List<PostRecord> posts = db.post().findMany(q -> q
            .where(w -> w.authorId().eq(ada.id()))
            .include(i -> i.author()));
        System.out.println("posts loaded with author: " + posts.size());

        // loaded but empty is [] , not null
        UserRecord lonely = db.user().create(UserCreateInput.builder(tag + "-lonely@example.com").build());
        System.out.println("empty include: "
            + db.user().findById(lonely.id(), q -> q.include(i -> i.posts())).orElseThrow().posts());

        // cascade: deleting the author removes the posts (onDelete = CASCADE)
        db.user().delete(ada.id());
        System.out.println("posts left: " + db.post().count(w -> w.authorId().eq(ada.id())));
        db.user().delete(lonely.id());
    }
}