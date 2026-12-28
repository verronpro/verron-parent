package pro.verron.skin.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ReportEnhancerTest {

    private static final String PAGE = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <title>Uses of Class Foo</title>
            </head>
            <body class="class-use">
            <h1>Uses of Class Foo</h1>
            </body>
            </html>
            """;

    private final ReportEnhancer enhancer =
            new ReportEnhancer("https://asciidoc.verron.pro/", "AsciiDoc Tools", "4.2.0", "2026-12-28");

    @Test
    void injectsCanonicalStylesheetAndBarForClassPage() {
        String result = enhancer.enhance(PAGE, "asciidoc-core/apidocs/pro/verron/Foo.html");

        assertTrue(result.contains("<link data-verron-reports=\"enhanced\" rel=\"canonical\" "
                + "href=\"https://asciidoc.verron.pro/asciidoc-core/apidocs/pro/verron/Foo.html\"/>"));
        assertTrue(result.contains("<link rel=\"stylesheet\" href=\"../../../../../css/report.css\"/>"));
        assertTrue(result.contains("data-verron-reports=\"enhanced\" role=\"navigation\""));
        assertTrue(result.contains("href=\"../../../../index.html\">asciidoc-core documentation</a>"));
        assertTrue(result.contains("href=\"../../../../project-reports.html\">All reports</a>"));
        assertTrue(result.contains("AsciiDoc Tools"));
        assertTrue(result.contains("4.2.0 &middot; 2026-12-28"));
    }

    @Test
    void stripsIndexHtmlFromCanonicalUrl() {
        String page = PAGE.replace("<body class=\"class-use\">", "<body>");
        String result = enhancer.enhance(page, "asciidoc-core/jacoco/index.html");

        assertTrue(result.contains("href=\"https://asciidoc.verron.pro/asciidoc-core/jacoco/\""));
        assertEquals("https://asciidoc.verron.pro/asciidoc-core/jacoco/",
                enhancer.canonicalUrl("asciidoc-core/jacoco/index.html"));
    }

    @Test
    void leavesSkinRenderedPagesWithCanonicalUntouched() {
        String skinPage = PAGE.replace("</head>",
                "<link rel=\"canonical\" href=\"https://asciidoc.verron.pro/asciidoc-core/surefire.html\"/>\n</head>");

        assertEquals(skinPage, enhancer.enhance(skinPage, "asciidoc-core/surefire.html"));
    }

    @Test
    void secondRunIsIdempotent() {
        String enhanced = enhancer.enhance(PAGE, "asciidoc-core/apidocs/index.html");

        assertEquals(enhanced, enhancer.enhance(enhanced, "asciidoc-core/apidocs/index.html"));
    }

    @Test
    void linksToSiblingReportsWhenPresent() {
        String result = enhancer.enhance(PAGE, "asciidoc-core/apidocs/pro/verron/Foo.html",
                Set.of("apidocs", "jacoco", "surefire.html"));

        assertTrue(result.contains("href=\"../../../../apidocs/index.html\">Javadoc</a>"));
        assertTrue(result.contains("href=\"../../../../jacoco/index.html\">JaCoCo</a>"));
        assertTrue(result.contains("href=\"../../../../surefire.html\">Surefire</a>"));
        assertFalse(result.contains(">Pitest</a>"));
    }

    @Test
    void addsModuleReportLinksToRootHub() {
        String hub = """
                <article class="home-main post-content">
                <section><h1>Generated Reports</h1></section>
                </article>
                """;

        String result = enhancer.enhanceReportHub(hub, Map.of(
                "", Set.of("surefire.html"),
                "asciidoc-core", Set.of("apidocs", "jacoco", "surefire.html"),
                "asciidoc-docx", Set.of("apidocs")));

        assertTrue(result.contains("<section data-verron-reports=\"hub\">"));
        assertTrue(result.contains("href=\"asciidoc-core/index.html\">asciidoc-core</a>"));
        assertTrue(result.contains("href=\"asciidoc-core/apidocs/index.html\">Javadoc</a>"));
        assertTrue(result.contains("href=\"asciidoc-core/jacoco/index.html\">JaCoCo</a>"));
        assertTrue(result.contains("href=\"asciidoc-core/project-reports.html\">All module reports</a>"));
        assertTrue(result.contains("href=\"asciidoc-docx/apidocs/index.html\">Javadoc</a>"));
        assertFalse(result.contains("Pitest"));
        assertEquals(result, enhancer.enhanceReportHub(result, Map.of(
                "", Set.of("surefire.html"),
                "asciidoc-core", Set.of("apidocs", "jacoco", "surefire.html"),
                "asciidoc-docx", Set.of("apidocs"))));
    }

    @Test
    void leavesHubUntouchedWhenNoModuleReportsExist() {
        String hub = "<article class=\"home-main post-content\"><h1>Generated Reports</h1></article>";

        assertEquals(hub, enhancer.enhanceReportHub(hub, Map.of("", Set.of("surefire.html"))));
    }

    @Test
    void escapesHtmlInProjectName() {
        ReportEnhancer escaping = new ReportEnhancer("https://example.test", "A & B <Tools>", "1.0", "");
        String result = escaping.enhance(PAGE, "mod/apidocs/index.html");

        assertTrue(result.contains(">A &amp; B &lt;Tools&gt;</a>"));
        assertFalse(result.contains("&middot;"));
    }
}
