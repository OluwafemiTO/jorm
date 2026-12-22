package dev.jorm.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/** Diffs the compiled entities against migrations/snapshot.json and writes a migration file. */
@Mojo(name = "migrate")
public class MigrateMojo extends JormMojo {
    @Parameter(property = "jorm.name", required = true)
    private String name;

    @Parameter(property = "jorm.acceptDrops", defaultValue = "false")
    private boolean acceptDrops;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        runMigrate(name, acceptDrops);
    }
}