// UpdatedAt.java
package dev.jorm.annotations;
import java.lang.annotation.*;

/** Set to the current time on every update. Implies DEFAULT now(). Instant or LocalDateTime only. */
@Retention(RetentionPolicy.SOURCE) @Target(ElementType.FIELD)
public @interface UpdatedAt {}