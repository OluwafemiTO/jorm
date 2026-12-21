// MigrateCmd.java
package dev.jorm.cli;

import dev.jorm.schema.*;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

@Command(name = "migrate",
         description = "Diff the compiled entities against the last snapshot and write a migration file.")
class MigrateCmd implements Callable<Integer> {
    @Option(names = "--name", required = true, description = "Short description, e.g. add_bio")
    String name;

    @Option(names = "--classes", defaultValue = "example-app/target/classes",
            description = "Compiled output containing jorm/snapshot.json (default: ${DEFAULT-VALUE})")
    Path classes;

    @Option(names = "--dir", defaultValue = "migrations",
            description = "Migrations folder (default: ${DEFAULT-VALUE})")
    Path dir;

    @Override
    public Integer call() throws Exception {
        Path current = classes.resolve("jorm/snapshot.json");
        if (!Files.exists(current)) {
            System.err.println("jorm: no snapshot at " + current + ". Build the app first (mvn install).");
            return 1;
        }
        Schema now = Snapshot.fromJson(Files.readString(current));

        Path previousFile = dir.resolve("snapshot.json");
        Schema previous = Files.exists(previousFile)
            ? Snapshot.fromJson(Files.readString(previousFile))
            : Schema.empty();

        List<Op> ops;
        try {
            ops = Differ.diff(previous, now);
        } catch (IllegalStateException e) {
            System.err.println("jorm: " + e.getMessage());
            return 1;
        }
        if (ops.isEmpty()) {
            System.out.println("No schema changes.");
            return 0;
        }

        String sql = PostgresDialect.render(ops);
        Path file = Migrations.create(dir, name, sql);
        Files.writeString(previousFile, Snapshot.toJson(now));   // only after the migration file is safely written

        System.out.println("Wrote " + file + " (" + ops.size() + " change" + (ops.size() == 1 ? "" : "s") + ")");
        sql.lines().filter(l -> l.startsWith(PostgresDialect.WARNING)).forEach(System.out::println);
        System.out.println("Review it, then run: apply");
        return 0;
    }
}