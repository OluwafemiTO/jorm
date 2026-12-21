// Filter.java
package dev.jorm.runtime;

import java.util.Collection;
import java.util.List;

/**
 * A filter on one column. Every method records a condition and returns the parent
 * where-builder, so conditions on different fields can be chained.
 */
public class Filter<T, P> {
    private final String column;
    private final List<Cond> sink;
    private final P parent;

    public Filter(String column, List<Cond> sink, P parent) {
        this.column = column;
        this.sink = sink;
        this.parent = parent;
    }

    protected final P add(Cmp cmp, Object value) {
        sink.add(new Cond(column, cmp, value));
        return parent;
    }

    /** eq(null) means IS NULL, because "= NULL" never matches in SQL. */
    public P eq(T value) { return value == null ? add(Cmp.IS_NULL, null) : add(Cmp.EQ, value); }

    /** not(null) means IS NOT NULL. Note that not(x) skips NULL rows, as SQL "<>" does. */
    public P not(T value) { return value == null ? add(Cmp.IS_NOT_NULL, null) : add(Cmp.NE, value); }

    public P in(Collection<? extends T> values) { return add(Cmp.IN, List.copyOf(values)); }

    public P notIn(Collection<? extends T> values) { return add(Cmp.NOT_IN, List.copyOf(values)); }

    public P isNull() { return add(Cmp.IS_NULL, null); }

    public P isNotNull() { return add(Cmp.IS_NOT_NULL, null); }
}