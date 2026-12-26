/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.frontend.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.ReducedMotion;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.assertj.core.api.SoftAssertions;
import org.assertj.core.data.Offset;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks without a stack where the page footer lies (REQ-UI-009): in a low window it follows the
 * content and nothing keeps room for it, in a higher one it is pinned and covers nothing. It
 * measures a list page, the starmap and a mission with the shipped stylesheets, scripts and footer
 * markup.
 */
@Tag("e2e")
@Tag("browser-sensitive")
class PageFooterE2eTest {

  private static final String ORIGIN = "https://page-footer.test";

  /** The rounding a published height and a fractional position allow, in CSS pixels. */
  private static final Offset<Double> ROUNDING = Offset.offset(1.0);

  /** A field in the middle of the list page. */
  private static final String FIELD = "#field-20";

  /** Waits until the page has published the heights of its header and its footer. */
  private static final String CHROME_IS_MEASURED =
      """
      () => ['--krt-header-height', '--krt-footer-height'].every(name =>
        document.documentElement.style.getPropertyValue(name) !== '')
      """;

  /** Measures the edges of the footer and of the page's content. */
  private static final String EDGES =
      """
      () => {
        const footer = document.querySelector('.krt-footer').getBoundingClientRect();
        const main = document.querySelector('main, .page-wrapper');
        const mainBottom = main.getBoundingClientRect().bottom;
        return {
          window: window.innerHeight,
          footerTop: footer.top,
          footerBottom: footer.bottom,
          mainBottom,
          contentBottom: mainBottom - parseFloat(getComputedStyle(main).paddingBottom)
        };
      }
      """;

  /** Measures the lower edges of what ends at the lower edge of the free window, where it shows. */
  private static final String LOWER_EDGES =
      """
      () => Object.fromEntries(
        ['.nav-rail', '.form-actions--sticky', '.map-page', '.map-page__panel--list']
          .map(selector => [selector, document.querySelector(selector)?.getBoundingClientRect()])
          .filter(([, box]) => box && box.height > 0)
          .map(([selector, box]) => [selector, box.bottom]))
      """;

  private static final String TO_THE_END =
      "() => window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'instant' })";

  private static Playwright playwright;
  private static Browser browser;

  /** The pages the checks measure. */
  private enum Fixture {

    /** A list with fields and a sticky save bar, longer than every window. */
    LIST,

    /** A page of one line, shorter than every window. */
    SHORT,

    /** The starmap as its template has it. */
    MAP("kernel/starmap", "pages/starmap/starmap-page"),

    /** The fields of the list on the page of a mission, which has a wrapper of its own. */
    MISSION("pages/mission/mission-detail");

    /** The stylesheets of the page beside the shared one, below {@code static/css}. */
    private final List<String> styles;

    Fixture(@NotNull String... styles) {
      this.styles = List.of(styles);
    }

    /** The page around its content: the header, a pinned navigation rail and the scripts. */
    private static final String PAGE =
        """
        <!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <link rel="stylesheet" href="/css/kernel/styles.css">%s
        <script type="module" src="/js/kernel/event-delegation.js"></script>
        <script type="module" src="/js/kernel/common-handlers.js"></script>
        <script type="module" src="/js/kernel/sidebar.js"></script>
        </head><body data-nav-mode="rail">
        <nav class="nav-rail" aria-label="Navigation"></nav>
        <header><nav><button type="button" class="hamburger-btn" id="hamburger" aria-label="Menü">
        <span></span></button><a class="brand" href="/">Basetool</a></nav></header>
        %s%s</body></html>
        """;

    /** The number of fields on a long page. */
    private static final int FIELDS = 40;

    /**
     * Builds the page with the shipped footer.
     *
     * @return the document
     * @throws IOException when a template cannot be read
     */
    private @NotNull String html() throws IOException {
      return PAGE.formatted(
          styles.stream()
              .map("<link rel=\"stylesheet\" href=\"/css/%s.css\">"::formatted)
              .collect(Collectors.joining()),
          switch (this) {
            case LIST -> "<main>" + form() + "</main>";
            case SHORT -> "<main><h1>Liste</h1></main>";
            case MAP -> cut("templates/starmap/starmap.html", "<main", "</main>");
            case MISSION -> "<div class=\"page-wrapper mission-page\">" + form() + "</div>";
          },
          cut("templates/kernel/fragments/footer.html", "<footer", "</footer>"));
    }

    private static @NotNull String form() {
      return IntStream.range(0, FIELDS)
          .mapToObj(
              """
              <div class="form-group"><input type="text" id="field-%d" aria-label="Feld"></div>
              """
                  ::formatted)
          .collect(
              Collectors.joining(
                  "",
                  "<h1>Liste</h1><form>",
                  """
                  <div class="form-actions form-actions--sticky">
                  <button type="button" class="btn">Speichern</button></div></form>
                  """));
    }

    private static @NotNull String cut(
        @NotNull String template, @NotNull String from, @NotNull String to) throws IOException {
      String text = Files.readString(StaticFixtureServer.RESOURCES.resolve(template));
      return text.substring(text.indexOf(from), text.indexOf(to) + to.length());
    }
  }

  /** Launches the configured browser. */
  @BeforeAll
  static void openBrowser() {
    playwright = Playwright.create();
    browser = E2eSupport.launchBrowser(playwright, false);
  }

  /** Releases the browser and the Playwright driver process. */
  @AfterAll
  static void closeBrowser() {
    if (browser != null) {
      browser.close();
    }
    if (playwright != null) {
      playwright.close();
    }
  }

  /**
   * On the first screen of a low window the footer covers nothing, and rail, save bar and map reach
   * the lower edge of the window; at the end of the page the footer follows the content directly.
   *
   * @param fixture the page
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   */
  @ParameterizedTest
  @CsvSource({
    "LIST, 844, 390",
    "LIST, 1280, 420",
    "LIST, 1280, 500",
    "MAP, 844, 390",
    "MAP, 1280, 420",
    "MISSION, 844, 390"
  })
  void theFooterFollowsTheContentInALowWindow(@NotNull Fixture fixture, int width, int height)
      throws IOException {
    try (BrowserContext context = contextOf(fixture, width, height)) {
      Page page = open(context);
      Map<String, Double> first = measure(page, EDGES);
      Map<String, Double> lower = measure(page, LOWER_EDGES);
      E2eSupport.capture(page, "page-footer-" + fixture + "-" + width + "x" + height);
      page.evaluate(TO_THE_END);
      Map<String, Double> end = measure(page, EDGES);

      SoftAssertions.assertSoftly(soft -> {
        soft.assertThat(first.get("footerTop"))
            .as("the footer starts below the first screen")
            .isGreaterThanOrEqualTo(first.get("window") - ROUNDING.value);
        soft.assertThat(lower.values())
            .as("what reaches the lower edge of the window: %s", lower)
            .isNotEmpty()
            .allSatisfy(edge -> assertThat(edge).isCloseTo(first.get("window"), ROUNDING));
        soft.assertThat(end.get("footerBottom"))
            .as("the page ends with the footer")
            .isCloseTo(end.get("window"), ROUNDING);
        soft.assertThat(end.get("footerTop"))
            .as("the footer follows the content")
            .isCloseTo(end.get("mainBottom"), ROUNDING);
      });
    }
  }

  /**
   * In a higher window the footer stays at the lower edge, above it the rail, the save bar and the
   * map end, and the end of the content comes to lie above it.
   *
   * @param fixture the page
   * @param width the viewport width in CSS pixels
   * @param height the viewport height in CSS pixels
   */
  @ParameterizedTest
  @CsvSource({"LIST, 1024, 768", "LIST, 1280, 501", "MAP, 1024, 768", "MISSION, 1024, 768"})
  void theFooterStaysPinnedInAHigherWindow(@NotNull Fixture fixture, int width, int height)
      throws IOException {
    try (BrowserContext context = contextOf(fixture, width, height)) {
      Page page = open(context);
      Map<String, Double> first = measure(page, EDGES);
      Map<String, Double> lower = measure(page, LOWER_EDGES);
      page.evaluate(TO_THE_END);
      Map<String, Double> end = measure(page, EDGES);

      SoftAssertions.assertSoftly(soft -> {
        soft.assertThat(first.get("footerBottom"))
            .as("the footer on the first screen")
            .isCloseTo(first.get("window"), ROUNDING);
        soft.assertThat(lower.values())
            .as("what ends at the footer: %s", lower)
            .isNotEmpty()
            .allSatisfy(edge -> assertThat(edge).isCloseTo(first.get("footerTop"), ROUNDING));
        soft.assertThat(end.get("footerBottom"))
            .as("the footer at the end")
            .isCloseTo(end.get("window"), ROUNDING);
        soft.assertThat(end.get("contentBottom"))
            .as("the content ends above the footer")
            .isLessThanOrEqualTo(end.get("footerTop") + ROUNDING.value);
      });
    }
  }

  /** The footer of a page without much content lies at the lower edge of a low window. */
  @Test
  void theFooterOfAShortPageLiesAtTheLowerEdge() throws IOException {
    try (BrowserContext context = contextOf(Fixture.SHORT, 1280, 420)) {
      Map<String, Double> edges = measure(open(context), EDGES);

      assertThat(edges.get("footerBottom")).isCloseTo(edges.get("window"), ROUNDING);
    }
  }

  /** A focused field stays where it is while the window becomes low and high again. */
  @Test
  void aFocusedFieldKeepsItsPlaceWhenTheWindowBecomesLow() throws IOException {
    try (BrowserContext context = contextOf(Fixture.LIST, 1280, 620)) {
      Page page = open(context);
      Locator field = page.locator(FIELD);
      field.evaluate(
          "el => { el.scrollIntoView({ block: 'center', behavior: 'instant' }); window.scrollBy({"
              + " top: 80, behavior: 'instant' }); el.focus({ preventScroll: true }); }");
      double before = topOf(field);

      for (int height : new int[] {420, 620}) {
        page.setViewportSize(1280, height);
        ScrollClearance.awaitRendering(page);

        assertThat(topOf(field)).as("at a height of %d px", height).isCloseTo(before, ROUNDING);
        assertThat(ScrollClearance.coveredEdges(field)).isEmpty();
        assertThat(field.evaluate("el => el === document.activeElement")).isEqualTo(true);
      }
    }
  }

  private static @NotNull BrowserContext contextOf(@NotNull Fixture fixture, int width, int height)
      throws IOException {
    BrowserContext context =
        browser.newContext(
            new Browser.NewContextOptions()
                .setViewportSize(width, height)
                .setReducedMotion(ReducedMotion.REDUCE));
    String html = fixture.html();
    context.route(ORIGIN + "/**", route -> StaticFixtureServer.serve(route, html));
    return context;
  }

  private static @NotNull Page open(@NotNull BrowserContext context) {
    Page page = context.newPage();
    page.navigate(ORIGIN + "/");
    page.evaluate("() => document.fonts.ready.then(() => true)");
    page.waitForFunction(CHROME_IS_MEASURED);
    ScrollClearance.awaitRendering(page);
    return page;
  }

  private static double topOf(@NotNull Locator element) {
    return ((Number) element.evaluate("el => el.getBoundingClientRect().top")).doubleValue();
  }

  private static @NotNull Map<String, Double> measure(@NotNull Page page, @NotNull String script) {
    return ((Map<?, ?>) page.evaluate(script))
        .entrySet().stream()
            .collect(
                Collectors.toMap(
                    entry -> (String) entry.getKey(),
                    entry -> ((Number) entry.getValue()).doubleValue()));
  }
}
