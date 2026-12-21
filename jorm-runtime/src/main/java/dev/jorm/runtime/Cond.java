// Cond.java  (replace)
package dev.jorm.runtime;

import java.util.List;

/** One WHERE condition. OR and NOT are column-less groups holding nested conditions in `value`. */
public record Cond(String column, Cmp cmp, Object value) {
    /** At least one branch must hold; each branch is a list of ANDed conditions. */
    public static Cond or(List<List<Cond>> branches) { return new Cond(null, Cmp.OR, branches); }

    /** The ANDed conditions must not all hold. */
    public static Cond not(List<Cond> inner) { return new Cond(null, Cmp.NOT, inner); }
}