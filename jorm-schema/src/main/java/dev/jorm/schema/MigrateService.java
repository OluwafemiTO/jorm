// MigrateService.java
package dev.jorm.schema;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** The migrate logic, shared by the CLI and the Maven plugin. */
public final class MigrateService {
    private MigrateService() {}

    /** `file` is null when there were no schema changes. */
    public record Result(Path file, int changes, List<String> warnings) {}

    /** A problem the user has to fix: missing snapshot, unsupported change, suspected rename. */
    public static final class MigrateException extends RuntimeException {
        public MigrateException(String message) { super(message); }
    }

    public static Result migrate(Path classesDir, Path migrationsDir, String name, boolean acceptDrops)
            throws IOException {
        Path current = classesDir.resolve("jorm/snapshot.json");
        if (!Files.exists(current)) {
            throw new MigrateException("no snapshot at " + current + ". Compile the project first (mvn compile).");
        }
        Schema now = Snapshot.fromJson(Files.readString(current));

        Path previousFile = migrationsDir.resolve("snapshot.json");
        Schema previous = Files.exists(previousFile)
            ? Snapshot.fromJson(Files.readString(previousFile))
            : Schema.empty();

        List<Op> ops;
        try {
            ops = Differ.diff(previous, now);
        } catch (IllegalStateException e) {
            throw new MigrateException(e.getMessage());
        }
        if (ops.isEmpty()) return new Result(null, 0, List.of());

        List<String> hints = renameHints(previous, ops);
        if (!hints.isEmpty() && !acceptDrops) {
            throw new MigrateException(String.join("\n", hints)
                + "\nNothing written. Add @RenamedFrom, or allow the drops if they are intended.");
        }

        String sql = PostgresDialect.render(ops);
        Path file = Migrations.create(migrationsDir, name, sql);
        Files.writeString(previousFile, Snapshot.toJson(now));   // only after the migration file is safely written

        List<String> warnings = sql.lines().filter(l -> l.startsWith(PostgresDialect.WARNING)).toList();
        return new Result(file, ops.size(), warnings);
    }

    /** A column dropped and another added with the same type in the same table is probably a rename. */
    private static List<String> renameHints(Schema previous, List<Op> ops) {
        Map<String, Map<String, ColumnDef>> before = new HashMap<>();
        for (TableDef t : previous.tables()) {
            Map<String, ColumnDef> cols = new HashMap<>();
            for (ColumnDef c : t.columns()) cols.put(c.name(), c);
            before.put(t.name(), cols);
        }

        List<String> hints = new ArrayList<>();
        for (Op d : ops) {
            if (!(d instanceof Op.DropColumn drop)) continue;
            ColumnDef dropped = before.getOrDefault(drop.table(), Map.of()).get(drop.column());
            if (dropped == null) continue;
            for (Op a : ops) {
                if (a instanceof Op.AddColumn add && add.table().equals(drop.table())
                        && add.column().type().equals(dropped.type())) {
                    hints.add("hint: '" + drop.table() + "." + drop.column() + "' is dropped and '"
                        + add.column().name() + "' added with the same type. If that is a rename, put @RenamedFrom(\""
                        + drop.column() + "\") on the field, otherwise you lose the data.");
                }
            }
        }
        return hints;
    }
}