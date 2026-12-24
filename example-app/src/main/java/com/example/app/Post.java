package com.example.app;

import dev.jorm.annotations.*;
import java.time.Instant;
import java.util.List;

@Entity
@Table(name = "articles")
@RenamedFrom("posts")
public class Post {
    @Id
    @GeneratedValue
    Integer id;

    String title;

    @Nullable @Text
    String body;

    @Default("0")
    Integer views;

    @Default("now()")
    Instant createdAt;

    @ManyToOne(onDelete = OnDelete.CASCADE)
    User author;

    @OneToMany(mappedBy = "post")
    List<PostTag> postTags;

    @UpdatedAt
    Instant updatedAt;
}