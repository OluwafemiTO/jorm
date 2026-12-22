// jorm-schema/src/test/java/dev/jorm/schema/DifferTest.java
package dev.jorm.schema;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DifferTest {
    private static ColumnDef id() { return new ColumnDef("id", "integer", false, true, false, null, null); }

    private static ColumnDef col(String name) {
        return new ColumnDef(name, "varchar(255)", true, false, false, null, null);
    }

    private static ColumnDef renamed(String name, String from) {
        return new ColumnDef(name, "varchar(255)", true, false, false, null, from);
    }

    private static TableDef table(String name, ColumnDef... cols) {
        return new TableDef(name, List.of(cols), "id", List.of(), null, List.of());
    }

    private static Schema schema(TableDef... tables) { return new Schema(List.of(tables)); }

    @Test
    void identicalSchemasProduceNoOperations() {
        Schema s = schema(table("users", id(), col("email")));
        assertTrue(Differ.diff(s, s).isEmpty());
    }

    @Test
    void newTableIsCreated() {
        TableDef users = table("users", id(), col("email"));
        assertEquals(List.of(new Op.CreateTable(users)), Differ.diff(Schema.empty(), schema(users)));
    }

    @Test
    void addedColumnBecomesAddColumn() {
        List<Op> ops = Differ.diff(
            schema(table("users", id(), col("email"))),
            schema(table("users", id(), col("email"), col("bio"))));
        assertEquals(List.of(new Op.AddColumn("users", col("bio"))), ops);
    }

    @Test
    void renamedFromKeepsTheColumn() {
        List<Op> ops = Differ.diff(
            schema(table("posts", id(), col("body"))),
            schema(table("posts", id(), renamed("content", "body"))));
        assertEquals(List.of(new Op.RenameColumn("posts", "body", "content", false, false)), ops);
    }

    @Test
    void withoutTheHintARenameIsAddThenDrop() {
        List<Op> ops = Differ.diff(
            schema(table("posts", id(), col("body"))),
            schema(table("posts", id(), col("content"))));
        assertEquals(2, ops.size());
        assertInstanceOf(Op.AddColumn.class, ops.get(0));
        assertInstanceOf(Op.DropColumn.class, ops.get(1));
    }

    @Test
    void foreignKeysAreAddedAfterBothTablesExist() {
        ForeignKeyDef fk = new ForeignKeyDef("author_id", "users", "id", "CASCADE");
        TableDef users = table("users", id());
        TableDef posts = new TableDef("posts", List.of(id(), col("author_id")), "id", List.of(fk), null, List.of());

        List<Op> ops = Differ.diff(Schema.empty(), schema(users, posts));

        assertEquals(3, ops.size());
        assertInstanceOf(Op.CreateTable.class, ops.get(0));
        assertInstanceOf(Op.CreateTable.class, ops.get(1));
        assertEquals(new Op.AddForeignKey("posts", fk), ops.get(2));
    }

    @Test
    void renamingATableKeepsItsForeignKeys() {
        ForeignKeyDef fk = new ForeignKeyDef("author_id", "users", "id", "CASCADE");
        TableDef users = table("users", id());
        List<ColumnDef> cols = List.of(id(), col("author_id"));
        TableDef posts = new TableDef("posts", cols, "id", List.of(fk), null, List.of());
        TableDef articles = new TableDef("articles", cols, "id", List.of(fk), "posts", List.of());

        List<Op> ops = Differ.diff(schema(users, posts), schema(users, articles));

        assertEquals(List.of(new Op.RenameTable("posts", "articles", List.of(), List.of("author_id"))), ops);
    }

    @Test
    void changedIndexIsDroppedAndAddedAgain() {
        IndexDef oldIx = new IndexDef("ix_pair", List.of("a", "b"), true);
        IndexDef newIx = new IndexDef("ix_pair", List.of("a", "b"), false);
        List<ColumnDef> cols = List.of(id(), col("a"), col("b"));

        List<Op> ops = Differ.diff(
            schema(new TableDef("t", cols, "id", List.of(), null, List.of(oldIx))),
            schema(new TableDef("t", cols, "id", List.of(), null, List.of(newIx))));

        assertEquals(List.of(new Op.DropIndex("t", "ix_pair", true), new Op.AddIndex("t", newIx)), ops);
    }
}