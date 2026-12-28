package pro.verron.skin.reports;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Enhances one generated report HTML page with a canonical URL, the report
 * stylesheet and a navigation bar back to the module documentation.
 *
 * <p>Pages that already carry a {@code <link rel="canonical">} (for example
 * pages rendered through the Maven skin) and pages upgraded by a previous run
 * are returned unchanged.</p>
 */
final class ReportEnhancer {

    private static final Pattern CANONICAL_LINK = Pattern.compile(
            "<link[^>]*\\brel\\s*=\\s*[\"']?canonical[\"']?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HEAD_END = Pattern.compile(
            "</head\\s*>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BODY_START = Pattern.compile(
            "(?is)<body\\b[^>]*>");
    private static final String MARKER = "data-verron-reports=\"enhanced\"";
    private static final String HUB_MARKER = "data-verron-reports=\"hub\"";
    private static final Pattern ARTICLE_END = Pattern.compile("(?is)</article\\s*>");
    private static final List<String> SIBLING_ORDER = List.of(
            "apidocs", "testapidocs", "jacoco", "pitest", "surefire.html");
    private static final Map<String, String> SIBLING_LABELS = Map.of(
            "apidocs", "Javadoc",
            "testapidocs", "Test Javadoc",
            "jacoco", "JaCoCo",
            "pitest", "Pitest",
            "surefire.html", "Surefire");

    private final String siteUrl;
    private final String projectName;
    private final String version;
    private final String buildDate;

    /**
     * @param siteUrl     site root URL, with or without trailing slash
     * @param projectName project display name shown in the report bar
     * @param version     project version shown in the report bar
     * @param buildDate   human-readable build date or label
     */
    ReportEnhancer(String siteUrl, String projectName, String version, String buildDate) {
        this.siteUrl = siteUrl.endsWith("/")
                ? siteUrl.substring(0, siteUrl.length() - 1)
                : siteUrl;
        this.projectName = projectName;
        this.version = version;
        this.buildDate = buildDate;
    }

    /**
     * @param html         the original generated report HTML
     * @param relativePath path of the page relative to the staging root, with
     *                     forward slashes, e.g. {@code asciidoc-core/apidocs/index.html}
     * @return the enhanced HTML, or the original HTML when no change is needed
     */
    String enhance(String html, String relativePath) {
        return enhance(html, relativePath, Set.of());
    }

    /**
     * @param html         the original generated report HTML
     * @param relativePath path of the page relative to the staging root
     * @param siblings     report kinds already present in the same module
     * @return the enhanced HTML, or the original HTML when no change is needed
     */
    String enhance(String html, String relativePath, Set<String> siblings) {
        if (html.contains(MARKER)) {
            return html;
        }
        if (CANONICAL_LINK.matcher(html).find()) {
            return html;
        }

        String normalizedPath = relativePath.replace('\\', '/');
        String[] segments = normalizedPath.split("/");
        int depth = segments.length;
        String prefixToSite = "../".repeat(depth);
        String prefixToModule = depth > 1 ? "../".repeat(depth - 1) : "";
        String moduleName = segments.length > 1 ? segments[0] : "";

        String headInjection = "\n<link " + MARKER + " rel=\"canonical\" href=\""
                + escapeAttribute(canonicalUrl(normalizedPath)) + "\"/>\n"
                + "<link rel=\"stylesheet\" href=\"" + prefixToSite + "css/report.css\"/>\n";

        String bodyInjection = reportBar(prefixToSite, prefixToModule, moduleName, siblings);

        String enhanced = insertBeforeClosingHead(html, headInjection);
        enhanced = insertAfterBodyStart(enhanced, bodyInjection);
        return enhanced;
    }

    /**
     * Adds a "Module Reports" section to the root {@code project-reports.html}
     * hub so every module's generated reports are reachable from one page.
     * Only report kinds actually present in staging are linked.
     *
     * @param html             the root project-reports page
     * @param siblingsByModule report kinds grouped by module name
     * @return the updated HTML, or the original when no change is needed
     */
    String enhanceReportHub(String html, Map<String, Set<String>> siblingsByModule) {
        if (html.contains(HUB_MARKER)) {
            return html;
        }
        List<Map.Entry<String, Set<String>>> modules = siblingsByModule.entrySet().stream()
                .filter(entry -> !entry.getKey().isEmpty() && !entry.getValue().isEmpty())
                .sorted(Map.Entry.comparingByKey())
                .toList();
        if (modules.isEmpty()) {
            return html;
        }

        StringBuilder section = new StringBuilder("\n<section ").append(HUB_MARKER).append(">\n")
                .append("<h2>Module Reports</h2>\n")
                .append("<table class=\"bodyTable\">\n")
                .append("<tr class=\"a\"><th>Module</th><th>Available reports</th></tr>\n");
        int row = 0;
        for (Map.Entry<String, Set<String>> entry : modules) {
            String module = escapeAttribute(entry.getKey());
            section.append("<tr class=\"").append(row++ % 2 == 0 ? "b" : "a").append("\">\n")
                    .append("<td><a href=\"").append(module).append("/index.html\">")
                    .append(escapeText(entry.getKey())).append("</a></td>\n<td>");
            List<String> links = new ArrayList<>();
            for (String kind : SIBLING_ORDER) {
                if (entry.getValue().contains(kind)) {
                    String target = kind.endsWith(".html") ? kind : kind + "/index.html";
                    links.add("<a href=\"" + module + "/" + target + "\">"
                            + SIBLING_LABELS.get(kind) + "</a>");
                }
            }
            links.add("<a href=\"" + module + "/project-reports.html\">All module reports</a>");
            section.append(String.join(" &middot; ", links)).append("</td>\n</tr>\n");
        }
        section.append("</table>\n</section>\n");

        Matcher matcher = ARTICLE_END.matcher(html);
        if (!matcher.find()) {
            return html;
        }
        return html.substring(0, matcher.start()) + section + html.substring(matcher.start());
    }

    String canonicalUrl(String relativePath) {
        String path = "/" + relativePath;
        if (path.endsWith("/index.html")) {
            path = path.substring(0, path.length() - "index.html".length());
        }
        return siteUrl + path;
    }

    private String reportBar(String prefixToSite, String prefixToModule, String moduleName,
                             Set<String> siblings) {
        StringBuilder bar = new StringBuilder();
        bar.append("\n<div class=\"verron-report-bar\" ").append(MARKER)
                .append(" role=\"navigation\" aria-label=\"Documentation\">\n");
        bar.append("  <a class=\"verron-report-bar__brand\" href=\"").append(prefixToSite)
                .append("index.html\">").append(escapeText(projectName)).append("</a>\n");
        bar.append("  <nav class=\"verron-report-bar__nav\">\n");
        if (!moduleName.isEmpty()) {
            bar.append("    <a href=\"").append(prefixToModule)
                    .append("index.html\">").append(escapeText(moduleName)).append(" documentation</a>\n");
        }
        for (String kind : SIBLING_ORDER) {
            if (siblings.contains(kind)) {
                String href = kind.endsWith(".html")
                        ? kind
                        : kind + "/index.html";
                bar.append("    <a href=\"").append(prefixToModule).append(href)
                        .append("\">").append(SIBLING_LABELS.get(kind)).append("</a>\n");
            }
        }
        bar.append("    <a href=\"").append(prefixToModule)
                .append("project-reports.html\">All reports</a>\n");
        bar.append("  </nav>\n");
        bar.append("  <span class=\"verron-report-bar__meta\">")
                .append(escapeText(version));
        if (buildDate != null && !buildDate.isBlank()) {
            bar.append(" &middot; ").append(escapeText(buildDate));
        }
        bar.append("</span>\n</div>\n");
        return bar.toString();
    }

    private static String insertBeforeClosingHead(String html, String injection) {
        Matcher matcher = HEAD_END.matcher(html);
        if (!matcher.find()) {
            return html;
        }
        int position = matcher.start();
        return html.substring(0, position) + injection + html.substring(position);
    }

    private static String insertAfterBodyStart(String html, String injection) {
        Matcher matcher = BODY_START.matcher(html);
        if (!matcher.find()) {
            return html;
        }
        int position = matcher.end();
        return html.substring(0, position) + injection + html.substring(position);
    }

    private static String escapeAttribute(String value) {
        return value.replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private static String escapeText(String value) {
        return value == null ? "" : value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
