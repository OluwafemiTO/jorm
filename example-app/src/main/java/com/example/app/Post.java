package com.example.app;

import dev.jorm.annotations.*;
import java.time.Instant;

@Entity
@Table(name = "posts")
public class Post {
    @Id @GeneratedValue
    Integer id;

    String title;

    @Nullable
    String body;

    @Default("now()")
    Instant createdAt;

    @ManyToOne(onDelete = OnDelete.CASCADE)
    User author;
}