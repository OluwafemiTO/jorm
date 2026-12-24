package dev.jorm.maven;

import dev.jorm.schema.MigrateService;
import dev.jorm.schema.Migrator;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Parameter;
import dev.jorm.schema.MigrationStatus;
import org.postgresql.ds.PGSimpleDataSource;

import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

/** Settings and steps shared by the jorm goals. */
public abstract class JormMojo extends AbstractMojo {
    /** Compiled classes; the processor writes jorm/snapshot.json here. */
    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
    protected File classesDirectory;

    @Parameter(property = "jorm.dir", defaultValue = "${project.basedir}/migrations")
    protected File migrationsDirectory;

    @Parameter(property = "jorm.url", defaultValue = "jdbc:postgresql://localhost:5432/jorm")
    protected String url;

    @Parameter(property = "jorm.user", defaultValue = "postgres")
    protected String user;

    @Parameter(property = "jorm.password", defaultValue = "postgres")
    protected String password;

    protected void runMigrate(String name, boolean acceptDrops) throws MojoFailureException, MojoExecutionException {
        try {
            MigrateService.Result r = MigrateService.migrate(
                classesDirectory.toPath(), migrationsDirectory.toPath(), name, acceptDrops);
            if (r.file() == null) {
                getLog().info("No schema changes.");
                return;
            }
            getLog().info("Wrote " + r.file() + " (" + r.changes() + " change" + (r.changes() == 1 ? "" : "s") + ")");
            r.warnings().forEach(w -> getLog().warn(w));
        } catch (MigrateService.MigrateException e) {
            throw new MojoFailureException(e.getMessage());
        } catch (IOException e) {
            throw new MojoExecutionException("Could not read or write migration files", e);
        }
    }

    protected void runApply() throws MojoFailureException, MojoExecutionException {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(url);
        ds.setUser(user);
        ds.setPassword(password);
        try {
            List<String> done = new Migrator(ds).apply(migrationsDirectory.toPath());
            if (done.isEmpty()) getLog().info("Database is up to date.");
            else done.forEach(n -> getLog().info("Applied " + n));
        } catch (IllegalStateException e) {
            throw new MojoFailureException(e.getMessage());
        } catch (IOException | SQLException e) {
            throw new MojoExecutionException("Could not apply migrations: " + e.getMessage(), e);
        }
    }

    protected PGSimpleDataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(url);
        ds.setUser(user);
        ds.setPassword(password);
        return ds;
    }

    protected void runStatus() throws MojoFailureException, MojoExecutionException {
        try {
            List<MigrationStatus.Entry> entries =
                MigrationStatus.check(dataSource(), migrationsDirectory.toPath());
            if (entries.isEmpty()) {
                getLog().info("No migrations found in " + migrationsDirectory);
                return;
            }
            boolean problem = false;
            for (MigrationStatus.Entry e : entries) {
                switch (e.state()) {
                    case APPLIED -> getLog().info("  applied  " + e.name());
                    case PENDING -> getLog().warn("  PENDING  " + e.name());
                    case EDITED -> {
                        getLog().error("  EDITED   " + e.name() + "  (changed after it was applied)");
                        problem = true;
                    }
                    case MISSING -> {
                        getLog().error("  MISSING  " + e.name() + "  (applied, but the file is gone)");
                        problem = true;
                    }
                }
            }
            if (problem) {
                throw new MojoFailureException("Some migrations were edited or are missing. Restore them from git.");
            }
        } catch (IOException | SQLException ex) {
            throw new MojoExecutionException("Could not read migration status: " + ex.getMessage(), ex);
        }
    }
}