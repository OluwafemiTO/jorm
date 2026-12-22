package com.example.app;

import dev.jorm.annotations.*;
import java.time.Instant;
import java.util.List;

@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue
    Integer id;

    @Unique
    String email;

    @Nullable
    String name;

    @Nullable
    String bio;

    @Default("'NG'")
    String country;

    @Nullable
    Integer age;

    @Default("now()")
    Instant createdAt;

    @OneToMany(mappedBy = "author")
    List<Post> posts;

    public enum Role {
        USER, ADMIN
    }

    @Default("'USER'")
    Role role;
}
