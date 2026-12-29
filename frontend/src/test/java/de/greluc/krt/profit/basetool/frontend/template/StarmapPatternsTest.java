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

package de.greluc.krt.profit.basetool.frontend.template;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Holds the design system's starmap patterns in the app: one symbol per kind of place in one colour
 * (REQ-MAP-029), readable edges, four tones per surface type, the star field that goes away under
 * forced colours (REQ-MAP-030), and arrangements by the page's own width (REQ-MAP-032).
 */
class StarmapPatternsTest {

  private static final String STARMAP_CSS = "static/css/kernel/starmap.css";

  private static final String STARMAP_PAGE_CSS = "static/css/pages/starmap/starmap-page.css";

  /**
   * The symbols the starmap names: the eight kinds of place, the system, the body and the signs.
   */
  private static final List<String> SYMBOLS =
      List.of(
          "landing",
          "gateway",
          "station",
          "outpost",
          "lagrange",
          "asteroid",
          "installation",
          "special",
          "system",
          "body",
          "stock-own",
          "stock-unit",
          "ship",
          "warning");

  /** WCAG AA minimum for the edge of a graphic. */
  private static final double MIN_GRAPHIC_CONTRAST = 3;

  private static final int SURFACE_STEPS = 4;

  private static final Pattern SYMBOL = Pattern.compile("<symbol id=\"krt-map-([a-z-]+)\"");

  private static final Pattern PAINT = Pattern.compile("(?:fill|stroke)=\"([^\"]+)\"");

  private static final Pattern ARRANGEMENT = Pattern.compile("@container map-page ([^{]+?) \\{");

  /** The rule that hides the star field, inside a block for forced colours. */
  private static final Pattern NO_STARS_UNDER_FORCED_COLOURS =
      Pattern.compile(
          "@media \\(forced-colors: active\\) \\{(?:[^{}]*\\{[^{}]*})*?"
              + "\\s*\\.map-starfield \\{\\s*display: none;\\s*}");

  @Test
  void theSpriteHoldsEverySymbolOnce() throws IOException, URISyntaxException {
    assertThat(SYMBOL.matcher(sprite()).results().map(match -> match.group(1)))
        .containsExactlyInAnyOrderElementsOf(SYMBOLS);
  }

  @Test
  void aSymbolTakesItsColoursFromThePageSoTheShapeAloneTellsTheKind()
      throws IOException, URISyntaxException {
    assertThat(PAINT.matcher(sprite()).results().map(match -> match.group(1)).distinct())
        .isNotEmpty()
        .allMatch(paint ->
            paint.equals("none") || paint.equals("currentColor") || paint.startsWith("var(--"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"rock", "ice", "desert", "gas", "city", "temperate", "volcanic", "star"})
  void aSurfaceTypeHasFourTonesFromDarkToLight(String type) throws IOException, URISyntaxException {
    String css = resource("static/css/kernel/styles.css");
    double[] canvas = CssColours.rgb(CssColours.token(css, "--color-canvas"));

    double previous = 0;
    for (int step = 1; step <= SURFACE_STEPS; step++) {
      double[] tone = CssColours.rgb(CssColours.token(css, "--krt-body-" + type + "-" + step));
      double contrast = CssColours.contrast(tone, canvas);
      assertThat(contrast).as("%s step %d", type, step).isGreaterThan(previous);
      previous = contrast;
    }
  }

  @Test
  void theEdgeOfABodyStandsOutFromTheCanvas() throws IOException, URISyntaxException {
    assertThat(CssRules.declarations(CssRules.read(STARMAP_CSS), ".map-body").getFirst())
        .contains("--map-body-edge: var(--color-gray-2-text)");

    String css = resource("static/css/kernel/styles.css");
    assertThat(
            CssColours.contrast(
                CssColours.rgb(CssColours.token(css, "--color-gray-2-text")),
                CssColours.rgb(CssColours.token(css, "--color-canvas"))))
        .isGreaterThanOrEqualTo(MIN_GRAPHIC_CONTRAST);
  }

  @Test
  void theStarFieldGoesAwayUnderForcedColours() throws IOException, URISyntaxException {
    assertThat(resource(STARMAP_CSS)).containsPattern(NO_STARS_UNDER_FORCED_COLOURS);
  }

  @Test
  void theArrangementFollowsTheWidthOfThePageItself() throws IOException, URISyntaxException {
    String css = resource(STARMAP_CSS);

    assertThat(css).contains("container: map-page / size;");
    assertThat(ARRANGEMENT.matcher(css).results().map(match -> match.group(1)).distinct())
        .containsExactlyInAnyOrder(
            "(width >= 1200px)",
            "(width < 768px)",
            "(width < 768px) or (height < 520px)",
            "((width < 768px) and (height < 520px)) or (height < 272px)",
            "(568px <= width < 768px) and (height < 520px)",
            "(568px <= width < 667px) and (height < 520px)");
  }

  @Test
  void aSheetAtFullHeightHidesWhatStandsOnTheMap() throws IOException, URISyntaxException {
    assertThat(CssRules.read(STARMAP_CSS))
        .anySatisfy(rule -> {
          assertThat(rule.selector())
              .contains("[data-sheet='full']")
              .endsWith("> .map-page__stage > :is(.map-top, .map-controls, .map-bottom)");
          assertThat(CssRules.declares(rule.body(), "display", "none")).isTrue();
        });
  }

  @Test
  void aNameTooLongForItsFieldEndsInAnEllipsis() throws IOException, URISyntaxException {
    assertThat(
            CssRules.declarations(
                CssRules.read("static/css/kernel/pickers.css"),
                ".krt-combobox .krt-combobox__input"))
        .anySatisfy(
            rule -> assertThat(CssRules.declares(rule, "text-overflow", "ellipsis")).isTrue());
    assertThat(
            CssRules.declarations(
                CssRules.read(STARMAP_PAGE_CSS), ".measure__fields .form-group > select"))
        .singleElement()
        .satisfies(
            rule -> assertThat(CssRules.declares(rule, "text-overflow", "ellipsis")).isTrue());
  }

  @Test
  void measurementAndRouteFadeAtACutEdgeButNeverOverAnOpenListOrTheButtonsOfAFlight()
      throws IOException, URISyntaxException {
    assertThat(CssRules.read(STARMAP_PAGE_CSS))
        .filteredOn(rule -> rule.body().contains("mask-image"))
        .singleElement()
        .satisfies(rule -> {
          assertThat(rule.selector())
              .isEqualTo(
                  ":is(.measure, .map-section):is(.is-clipped-start, .is-clipped-end)"
                      + ":not( :has([aria-expanded='true'], .map-section__actions--flight) )");
          assertThat(rule.body()).contains("to bottom");
        });
  }

  private static @NotNull String sprite() throws IOException, URISyntaxException {
    return resource("templates/kernel/fragments/map-symbols.html");
  }

  private static @NotNull String resource(@NotNull String path)
      throws IOException, URISyntaxException {
    return Files.readString(CssSources.mainResources().resolve(path), StandardCharsets.UTF_8)
        .replace("\r\n", "\n");
  }
}
