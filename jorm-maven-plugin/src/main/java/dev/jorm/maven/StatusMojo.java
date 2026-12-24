// StatusMojo.java
package dev.jorm.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

/** Lists applied, pending, edited and missing migrations. Fails if any are edited or missing. */
@Mojo(name = "status")
public class StatusMojo extends JormMojo {
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        runStatus();
    }
}