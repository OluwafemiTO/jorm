// PostTag.java
package com.example.app;

import dev.jorm.annotations.*;

@Entity
@Table(name = "post_tags",
       indexes = @Index(name = "uq_post_tags_pair", fields = {"post", "tag"}, unique = true))
public class PostTag {
    @Id @GeneratedValue
    Integer id;

    @ManyToOne(onDelete = OnDelete.CASCADE)
    Post post;

    @ManyToOne(onDelete = OnDelete.CASCADE)
    Tag tag;
}