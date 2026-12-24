// Increment.java  (jorm-runtime)
package dev.jorm.runtime;

/** An update that adds to the current value in SQL (col = col + ?) instead of replacing it. */
public record Increment(Number by) {}