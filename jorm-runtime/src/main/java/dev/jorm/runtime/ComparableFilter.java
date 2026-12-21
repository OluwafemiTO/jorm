// ComparableFilter.java
package dev.jorm.runtime;

import java.util.List;
import java.util.Objects;

/** Adds range comparisons. Used for numbers, dates, timestamps and UUIDs. */
public class ComparableFilter<T, P> extends Filter<T, P> {
    public ComparableFilter(String column, List<Cond> sink, P parent) { super(column, sink, parent); }

    public P gt(T v)  { return add(Cmp.GT,  Objects.requireNonNull(v)); }
    public P gte(T v) { return add(Cmp.GTE, Objects.requireNonNull(v)); }
    public P lt(T v)  { return add(Cmp.LT,  Objects.requireNonNull(v)); }
    public P lte(T v) { return add(Cmp.LTE, Objects.requireNonNull(v)); }

    /** Inclusive on both ends. */
    public P between(T lo, T hi) {
        add(Cmp.GTE, Objects.requireNonNull(lo));
        return add(Cmp.LTE, Objects.requireNonNull(hi));
    }
}