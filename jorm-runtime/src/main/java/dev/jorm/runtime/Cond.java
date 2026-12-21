// Cond.java
package dev.jorm.runtime;

/** One WHERE condition: column <cmp> value. */
public record Cond(String column, Cmp cmp, Object value) {}