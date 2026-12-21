// ApplyCmd.java
package dev.jorm.cli;

import dev.jorm.schema.Migrator;
import org.postgresql.ds.PGSimpleDataSource;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Callable;

@Command(name = "apply", description = "Apply pending migrations to the database.")
class ApplyCmd implements Callable<Integer> {
    @Option(names = "--url", defaultValue = "${env:JORM_URL:-jdbc:postgresql://localhost:5434/jorm}",
            description = "JDBC URL (env JORM_URL)")
    String url;

    @Option(names = "--user", defaultValue = "${env:JORM_USER:-postgres}", description = "DB user (env JORM_USER)")
    String user;

    @Option(names = "--password", defaultValue = "${env:JORM_PASSWORD:-postgres}",
            description = "DB password (env JORM_PASSWORD)")
    String password;

    @Option(names = "--dir", defaultValue = "migrations", description = "Migrations folder (default: ${DEFAULT-VALUE})")
    Path dir;

    @Override
    public Integer call() throws Exception {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(url);
        ds.setUser(user);
        ds.setPassword(password);
        try {
            List<String> done = new Migrator(ds).apply(dir);
            if (done.isEmpty()) System.out.println("Database is up to date.");
            else done.forEach(n -> System.out.println("Applied " + n));
            return 0;
        } catch (IllegalStateException | SQLException e) {
            System.err.println("jorm: " + e.getMessage());
            return 1;
        }
    }
}