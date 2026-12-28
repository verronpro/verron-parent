package pro.verron.skin.reports;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Enhances the generated report pages of a staged Maven site.
 *
 * <p>Walks the report directories ({@code apidocs}, {@code testapidocs},
 * {@code jacoco}, {@code pitest}) inside the staging directory, injects a
 * canonical link, the report stylesheet and a navigation bar back to the module
 * documentation. Pages already carrying a canonical link are left untouched.</p>
 */
@Mojo(name = "enhance", defaultPhase = LifecyclePhase.NONE, requiresProject = true, threadSafe = true)
public class EnhanceReportsMojo extends AbstractMojo {

    private static final String REPORT_CSS_RESOURCE = "/pro/verron/skin/reports/report.css";

    /**
     * Directory containing the staged site produced by {@code site:stage}.
     */
    @Parameter(defaultValue = "${project.build.directory}/staging",
            property = "skinReports.stagingDirectory")
    private File stagingDirectory;

    /**
     * Public site URL used to build canonical links, for example
     * {@code https://asciidoc.verron.pro}.
     */
    @Parameter(defaultValue = "${project.url}", property = "skinReports.siteUrl")
    private String siteUrl;

    /**
     * Project display name shown in the report bar.
     */
    @Parameter(defaultValue = "${project.name}", property = "skinReports.projectName")
    private String projectName;

    /**
     * Project version shown in the report bar.
     */
    @Parameter(defaultValue = "${project.version}", property = "skinReports.version")
    private String version;

    /**
     * Optional build label (date, commit, run id) shown in the report bar.
     * Defaults to the current date.
     */
    @Parameter(property = "skinReports.buildDate")
    private String buildDate;

    /**
     * Names of the report directories to enhance, searched anywhere under the
     * staging directory.
     */
    @Parameter(property = "skinReports.reportDirectories",
            defaultValue = "apidocs,testapidocs,jacoco,pitest")
    private List<String> reportDirectories;

    @Override
    public void execute() throws MojoExecutionException {
        if (stagingDirectory == null || !stagingDirectory.isDirectory()) {
            getLog().info("No staged site at " + stagingDirectory + ", skipping report enhancement.");
            return;
        }
        if (siteUrl == null || siteUrl.isBlank()) {
            throw new MojoExecutionException(
                    "skinReports.siteUrl is empty; configure <url> in the project POM or pass "
                            + "-DskinReports.siteUrl=https://host");
        }

        String label = buildDate == null || buildDate.isBlank()
                ? LocalDate.now().toString()
                : buildDate;
        ReportEnhancer enhancer = new ReportEnhancer(siteUrl, projectName, version, label);
        Path staging = stagingDirectory.toPath();

        int enhanced = 0;
        int skipped = 0;
        try {
            Map<String, Set<String>> siblingsByModule = siblingsByModule(staging);
            for (Path reportDirectory : reportDirectories(staging)) {
                List<Path> pages;
                try (Stream<Path> walk = Files.walk(reportDirectory)) {
                    pages = walk.filter(Files::isRegularFile)
                            .filter(path -> path.getFileName().toString().endsWith(".html"))
                            .toList();
                }
                for (Path page : pages) {
                    String html = Files.readString(page, StandardCharsets.UTF_8);
                    String relativePath = staging.relativize(page).toString().replace('\\', '/');
                    String module = relativePath.contains("/")
                            ? relativePath.substring(0, relativePath.indexOf('/'))
                            : "";
                    String updated = enhancer.enhance(html, relativePath,
                            siblingsByModule.getOrDefault(module, Set.of()));
                    if (updated.equals(html)) {
                        skipped++;
                    } else {
                        Files.writeString(page, updated, StandardCharsets.UTF_8);
                        enhanced++;
                    }
                }
            }
            if (enhanced > 0) {
                copyReportStylesheet(staging);
            }
            Path hub = staging.resolve("project-reports.html");
            if (Files.isRegularFile(hub)) {
                String html = Files.readString(hub, StandardCharsets.UTF_8);
                String updated = enhancer.enhanceReportHub(html, siblingsByModule);
                if (!updated.equals(html)) {
                    Files.writeString(hub, updated, StandardCharsets.UTF_8);
                    getLog().info("Enhanced report hub at " + staging.relativize(hub));
                }
            }
        } catch (IOException e) {
            throw new MojoExecutionException("Failed to enhance report pages in " + staging, e);
        }
        getLog().info("Enhanced " + enhanced + " report page(s), left " + skipped + " unchanged.");
    }

    private List<Path> reportDirectories(Path staging) throws IOException {
        try (Stream<Path> walk = Files.walk(staging, 2)) {
            return walk.filter(Files::isDirectory)
                    .filter(path -> reportDirectories.contains(path.getFileName().toString()))
                    .toList();
        }
    }

    private Map<String, Set<String>> siblingsByModule(Path staging) throws IOException {
        Map<String, Set<String>> byModule = new HashMap<>();
        try (Stream<Path> walk = Files.walk(staging, 2)) {
            for (Path path : walk.toList()) {
                Path relative = staging.relativize(path);
                if (relative.getNameCount() > 2) {
                    continue;
                }
                String name = path.getFileName().toString();
                boolean isReportDir = Files.isDirectory(path) && reportDirectories.contains(name);
                boolean isSurefire = Files.isRegularFile(path) && "surefire.html".equals(name);
                if (!isReportDir && !isSurefire) {
                    continue;
                }
                String module = relative.getNameCount() == 2
                        ? relative.getName(0).toString()
                        : "";
                byModule.computeIfAbsent(module, key -> new HashSet<>()).add(name);
            }
        }
        return byModule;
    }

    private void copyReportStylesheet(Path staging) throws IOException {
        Path cssDirectory = staging.resolve("css");
        Files.createDirectories(cssDirectory);
        try (InputStream css = EnhanceReportsMojo.class.getResourceAsStream(REPORT_CSS_RESOURCE)) {
            if (css == null) {
                throw new IOException("Missing classpath resource " + REPORT_CSS_RESOURCE);
            }
            Files.write(cssDirectory.resolve("report.css"), css.readAllBytes());
        }
    }
}
