// Tag.java
package com.example.app;

import dev.jorm.annotations.*;
import java.util.List;

@Entity
@Table(name = "tags")
public class Tag {
    @Id @GeneratedValue
    Integer id;

    @Unique
    String name;

    @OneToMany(mappedBy = "tag")
    List<PostTag> postTags;
}