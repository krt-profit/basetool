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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialCategoryDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialMatrixItemDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialPriceDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialPriceOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.TerminalDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.TradingCategoryDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.support.PageStylesheets;
import de.greluc.krt.profit.basetool.frontend.support.StarmapPlaces;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Render tests for the {@code /materials} listing and {@code /materials/{id}} detail pages: the
 * delegated filter and toggle bindings appear in the output and the page renders completely, which
 * fails if a Java list is inlined into the page script again.
 */
@SpringBootTest
class MaterialsPageControllerMvcTest {

  private static final UUID METAL = UUID.fromString("5b0c9a6e-0f1d-4a53-8f39-6a4c7f1a2b10");
  private static final UUID ALLOY = UUID.fromString("5b0c9a6e-0f1d-4a53-8f39-6a4c7f1a2b11");

  /** The no-break spaces a category option is indented by for each level of the tree. */
  private static final int SPACES_PER_LEVEL = 3;

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void materialMiningData_rendersSourceCharacteristicsAndResourceLocationsInTheLiveFragment()
      throws Exception {
    UUID id = UUID.randomUUID();
    var mining =
        de.greluc.krt.profit.basetool.frontend.catalogue.model.CommodityMiningData.builder()
            .tier(2)
            .instability(0.4)
            .resistance(0.7)
            .volatility(0.2)
            .mineable(true)
            .shipMineable(true)
            .boxSizesScu(List.of(1.0, 8.0))
            .commodityGroups(List.of("Metal"))
            .methods(List.of("Mining"))
            .systems(List.of("Stanton"))
            .locations(
                List.of(
                    new de.greluc.krt.profit.basetool.frontend.catalogue.model.CommodityMiningData
                        .Location(
                        UUID.randomUUID(),
                        "Resource Field",
                        "Resource Field Alpha",
                        "Stanton",
                        "Asteroid Belt",
                        "Crusader",
                        "Planet",
                        List.of(
                            new de.greluc.krt.profit.basetool.frontend.catalogue.model
                                .CommodityMiningData.Occurrence("Metallic", "Ore", 100, 800, 3)))))
            .build();
    MaterialDto material =
        new MaterialDto(
            id,
            "Agricium",
            "RAW",
            "SCU",
            null,
            null,
            null,
            false,
            false,
            false,
            false,
            false,
            false,
            true,
            0L,
            mining);
    stubDetail(material, List.of());

    String html =
        mockMvc
            .perform(get("/materials/" + id).param("fragment", "catalogue").param("lang", "en"))
            .andExpect(status().isOk())
            .andExpect(view().name("catalogue/material-detail :: materialDetails"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains(
            "material-wiki-mining",
            "Mining and cargo",
            "Source: SC Wiki",
            "Instability",
            "0.4",
            "Resistance",
            "0.7",
            "Metal",
            "1.0, 8.0",
            "Resource Field Alpha",
            "Metallic",
            "100",
            "800",
            "Stanton")
        .doesNotContain("<!DOCTYPE html>");
  }

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @WithMockUser
  void listMaterials_rendersCategoryToggleBindingAndCompletesScript() throws Exception {
    MaterialPriceOverviewDto dto =
        new MaterialPriceOverviewDto(
            UUID.randomUUID(),
            "Aluminum",
            new MaterialCategoryDto(UUID.randomUUID(), "Mineral", 0L),
            false,
            false,
            false,
            new BigDecimal("5.0"),
            new BigDecimal("7.0"));
    PageResponse<MaterialPriceOverviewDto> pageResponse =
        new PageResponse<>(List.of(dto), 0, 10000, 1, 1, List.of());

    when(backendApiClient.get(
            eq("/api/v1/materials/prices-overview?size=10000&sort=name,asc"), anyTypeRef()))
        .thenReturn(pageResponse);

    mockMvc
        .perform(get("/materials"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("src=\"/js/catalogue/materials.js\"")))
        .andExpect(content().string(containsString("data-trigger=\"materials-toggle-grouping\"")))
        .andExpect(content().string(containsString("id=\"materialsGrouped\"")))
        .andExpect(content().string(containsString("id=\"materialsFlat\"")))
        .andExpect(content().string(containsString("</body>")))
        .andExpect(content().string(containsString("</html>")))
        .andExpect(content().string(containsString("<datalist id=\"materialNames-data\">")))
        .andExpect(content().string(containsString("<option value=\"Aluminum\">")))
        .andExpect(
            PageStylesheets.content(
                containsString(
                    ".form-group input:where(:not([type='checkbox'], [type='radio']))")));
  }

  /**
   * Renders {@code /materials} in German with the given materials from the backend.
   *
   * @param materials the materials the backend returns
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private String renderListing(List<MaterialPriceOverviewDto> materials) throws Exception {
    when(backendApiClient.get(
            eq("/api/v1/materials/prices-overview?size=10000&sort=name,asc"), anyTypeRef()))
        .thenReturn(new PageResponse<>(materials, 0, 10000, materials.size(), 1, List.of()));
    return mockMvc
        .perform(get("/materials").locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * The listing renders on the list pattern (REQ-UI-027): page head with eyebrow and count, the
   * toolbar search, the grouping switch, one collapsed section per category and a hidden empty
   * state.
   */
  @Test
  @WithMockUser
  void listMaterials_rendersTheListPattern() throws Exception {
    String html =
        renderListing(
            List.of(
                new MaterialPriceOverviewDto(
                    UUID.randomUUID(),
                    "Aluminum",
                    new MaterialCategoryDto(UUID.randomUUID(), "Mineral", 0L),
                    false,
                    false,
                    false,
                    new BigDecimal("5.0"),
                    new BigDecimal("1234.565"))));

    assertThat(html)
        .containsPattern("class=\"price-value\"[^>]*>5 aUEC<")
        .containsPattern("class=\"price-value\"[^>]*>1\\.234,57 aUEC<")
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\"[^>]*>Handel<")
        .containsPattern("<h1>Material-Übersicht</h1>")
        .containsPattern("data-testid=\"page-head-count\"[^>]*>1<")
        .doesNotContain("class=\"greeting")
        .doesNotContain("class=\"hud-box mt-2\"")
        .doesNotContain("btn--cta")
        .doesNotContain("krtm-display-none")
        .doesNotContain("kind-header");
    assertThat(html)
        .contains("class=\"toolbar__search\"")
        .containsPattern("type=\"search\" id=\"materialFilter\" data-trigger=\"materials-filter\"")
        .containsPattern(
            "<label class=\"krt-switch\"[^>]*>\\s*<input type=\"checkbox\" role=\"switch\""
                + " id=\"groupByCategory\"")
        .containsPattern(
            "class=\"kind-toggle\"[^>]*aria-expanded=\"false\"[^>]*aria-controls=\"materials-kind-0\"")
        .contains(">Mineral<")
        .containsPattern("id=\"materials-kind-0\" hidden")
        .containsPattern("id=\"materialsFlat\" class=\"grid-auto-cards\" hidden")
        .containsPattern("id=\"noResultsMsg\"[^>]*hidden")
        .contains("data-testid=\"empty-state\"")
        .containsPattern(
            "data-testid=\"materials-price-hint\"[^>]*>Min\\. Einkaufspreis und Max\\."
                + " Verkaufspreis: Je Terminal zählt der UEX-Durchschnittspreis");
  }

  /** An empty catalogue shows the empty state right away. */
  @Test
  @WithMockUser
  void listMaterials_withoutMaterials_showsTheEmptyState() throws Exception {
    String html = renderListing(List.of());

    assertThat(html)
        .contains("id=\"noResultsMsg\" class=\"card card--flush\">")
        .contains("data-testid=\"empty-state\"")
        .contains("Keine Materialien gefunden.")
        .containsPattern("data-testid=\"page-head-count\"[^>]*>0<");
  }

  /**
   * The matrix-overview shell ({@code GET /materials/overview}) must render the category-grouping
   * toggle checkbox. The flat-vs-grouped switch itself is applied client-side by {@code
   * /js/catalogue/materials-matrix.js}; this test only pins that the control the script binds to is
   * present in the shipped shell.
   */
  @Test
  @WithMockUser
  void getMatrixOverview_rendersGroupByCategoryToggle() throws Exception {
    PageResponse<MaterialMatrixItemDto> emptyPage =
        new PageResponse<>(List.of(), 0, 100000, 0, 0, List.of());
    when(backendApiClient.getCached(eq(CachedCatalog.MATERIALS_MATRIX), anyTypeRef()))
        .thenReturn(emptyPage);

    mockMvc
        .perform(get("/materials/overview"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("id=\"filterGroupByCategory\"")))
        .andExpect(content().string(containsString("</html>")));
  }

  /**
   * The detail page renders completely with its script, the terminal search, a sort button in each
   * of the four column headers instead of a sort segment, and the planet-stripe stylesheet.
   */
  @Test
  @WithMockUser
  void getMaterialDetail_ShouldRenderSearchAndSortControls() throws Exception {
    UUID id = UUID.randomUUID();
    stubDetail(
        material(id, null, false, false),
        List.of(price("Area18", new BigDecimal("5.0"), new BigDecimal("7.0"))));

    mockMvc
        .perform(get("/materials/" + id))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("src=\"/js/catalogue/material-detail.js\"")))
        .andExpect(content().string(containsString("</body>")))
        .andExpect(content().string(containsString("</html>")))
        .andExpect(content().string(containsString("id=\"terminalFilter\"")))
        .andExpect(content().string(not(containsString("name=\"terminalSort\""))))
        .andExpect(content().string(containsString("data-testid=\"price-sort-terminal\"")))
        .andExpect(content().string(containsString("data-testid=\"price-sort-location\"")))
        .andExpect(content().string(containsString("data-testid=\"price-sort-buy\"")))
        .andExpect(
            content()
                .string(
                    matchesPattern(
                        "(?s).*<th scope=\"col\" class=\"num\" data-sort-col=\"sell\""
                            + " aria-sort=\"descending\">\\s*<button type=\"button\""
                            + " class=\"sort-header\" data-sort-key=\"sell\""
                            + " data-sort-first=\"desc\".*")))
        .andExpect(content().string(containsString("data-terminal=\"Area18\"")))
        .andExpect(PageStylesheets.content(containsString(".md-terminal-row.planet-hurston")));
  }

  /**
   * The detail page sits on the detail pattern: back-link eyebrow, category and flag chips, four
   * price figures and the terminal table sorted by sale price, with a planet tint per row.
   */
  @Test
  @WithMockUser
  void getMaterialDetail_rendersHeadChipsFiguresAndSortedTable() throws Exception {
    UUID id = UUID.randomUUID();
    stubDetail(
        material(id, new MaterialCategoryDto(UUID.randomUUID(), "Mineral", 0L), true, true),
        List.of(
            price("Lorville CBD", null, new BigDecimal("88.2")),
            price("Area18 TDD", new BigDecimal("80"), new BigDecimal("89.6"))));
    when(backendApiClient.getCached(eq(CachedCatalog.MATERIALS_MATRIX), anyTypeRef()))
        .thenReturn(
            new PageResponse<>(
                List.of(matrixItem(id, "Area18 TDD", "ArcCorp", "Area18")),
                0,
                100000,
                1,
                1,
                List.of()));

    String html =
        mockMvc
            .perform(get("/materials/" + id).locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("<a class=\"page-eyebrow\" href=\"/materials\"")
        .containsPattern("<h1>Aluminum</h1>")
        .containsPattern("class=\"chip\"\\s+data-testid=\"material-category\">Mineral<")
        .contains("class=\"chip chip--danger\" data-testid=\"material-flag-illegal\"")
        .contains("class=\"chip chip--warning\" data-testid=\"material-flag-volatile-qt\"")
        .doesNotContain("material-flag-volatile-time")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box")
        .doesNotContain("krtm-")
        .doesNotContain("colspan")
        .contains("data-testid=\"kpi-best-sell\"")
        .contains("data-testid=\"kpi-best-buy\"")
        .contains("data-testid=\"kpi-average-sell\"")
        .contains("data-testid=\"kpi-updated\"")
        .containsPattern("class=\"kpi-value\">89,6<")
        .containsPattern("class=\"kpi-value\">80<")
        .containsPattern("class=\"kpi-value\">88,9<")
        .contains("data-table data-table--stack")
        .containsPattern("md-terminal-row planet-arccorp\"\\s+data-terminal=\"Area18 TDD\"")
        .contains(">ArcCorp · Area18<");
    assertThat(html.indexOf("data-terminal=\"Area18 TDD\""))
        .isLessThan(html.indexOf("data-terminal=\"Lorville CBD\""));
  }

  /**
   * Every terminal row shows when UEX last updated its price, as a relative age with the absolute
   * time below it; an update older than seven days is marked stale by icon and hidden text, and a
   * row without an update time shows a dash.
   */
  @Test
  @WithMockUser
  void getMaterialDetail_showsTheUexUpdateAgePerRowAndMarksStaleOnes() throws Exception {
    UUID id = UUID.randomUUID();
    Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    Instant fresh = now.minus(Duration.ofHours(3)).minus(Duration.ofMinutes(1));
    Instant old = now.minus(Duration.ofDays(19)).minus(Duration.ofHours(1));
    stubDetail(
        material(id, null, false, false),
        List.of(
            price("Fresh TDD", null, new BigDecimal("90"), fresh),
            price("Old CBD", null, new BigDecimal("80"), old),
            price("Unknown Post", null, new BigDecimal("70"), null)));

    String html =
        mockMvc
            .perform(get("/materials/" + id).locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("<th scope=\"col\" class=\"num\">UEX-Stand</th>")
        .contains(">Letzter UEX-Sync<")
        .contains("<time datetime=\"" + fresh + "\"")
        .contains("<time datetime=\"" + old + "\"")
        .contains(">vor 3 Std<")
        .contains(">vor 19 Tagen<")
        .containsPattern("class=\"cell-sub\">\\d{2}\\.\\d{2}\\. \\d{2}:\\d{2}<")
        .containsPattern("data-label=\"UEX-Stand\"");
    String freshCell = cellOf(html, "Fresh TDD");
    String oldCell = cellOf(html, "Old CBD");
    String unknownCell = cellOf(html, "Unknown Post");
    assertThat(freshCell).doesNotContain("md-uex-age--stale").doesNotContain("krt-icon-warning");
    assertThat(oldCell)
        .contains("md-uex-age--stale")
        .contains("#krt-icon-warning")
        .contains("class=\"visually-hidden\">veraltet<");
    assertThat(unknownCell).contains("md-price--none").doesNotContain("<time");
  }

  /**
   * A row shows UEX's average sale price below the price, the SCU averages as the price cell's
   * tooltip and the container range with the full list as its tooltip; a row without them shows
   * neither.
   */
  @Test
  @WithMockUser
  void getMaterialDetail_showsTheUexAveragesAndContainerSizes() throws Exception {
    UUID id = UUID.randomUUID();
    stubDetail(
        material(id, null, false, false),
        List.of(
            new MaterialPriceDto(
                UUID.randomUUID(),
                "Area18 TDD",
                null,
                new BigDecimal("3800"),
                null,
                null,
                0,
                4,
                null,
                new BigDecimal("3750"),
                null,
                120L,
                40L,
                List.of(1, 2, 4, 8, 16, 24, 32),
                null,
                null,
                new BigDecimal("3750")),
            price("Plain Post", null, new BigDecimal("70"))));

    String html =
        mockMvc
            .perform(get("/materials/" + id).locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains(">Container (SCU)</th>")
        .contains("title=\"Ø Nachfrage 120 SCU · Ø Bestand 40 SCU\"")
        .contains("class=\"cell-sub md-price-avg\">Ø 3.750<")
        .contains("title=\"1, 2, 4, 8, 16, 24, 32\"")
        .containsPattern("data-testid=\"material-price-containers\"[^>]*>1–32<")
        .containsPattern("class=\"kpi-value\">3\\.750<")
        .containsPattern("data-testid=\"material-price-sell\"[^>]*><span>3\\.800<")
        .containsPattern(
            "data-testid=\"kpi-price-hint\"[^>]*>Bester Verkauf, bester Einkauf und Ø Verkauf"
                + " rechnen mit dem UEX-Durchschnittspreis je Terminal");
    String plainRow = html.substring(html.indexOf("data-terminal=\"Plain Post\""));
    plainRow = plainRow.substring(0, plainRow.indexOf("</tr>"));
    assertThat(plainRow)
        .doesNotContain("md-price-avg")
        .containsPattern("data-testid=\"material-price-containers\"[^>]*>–<");
  }

  /** A material without prices shows the empty state instead of a table. */
  @Test
  @WithMockUser
  void getMaterialDetail_withoutPrices_showsTheEmptyState() throws Exception {
    UUID id = UUID.randomUUID();
    stubDetail(material(id, null, false, false), List.of());

    String html =
        mockMvc
            .perform(get("/materials/" + id).locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("id=\"noDataRow\" class=\"card card--flush\"")
        .contains("data-testid=\"empty-state\"")
        .contains("Keine Preisdaten verfügbar.")
        .doesNotContain("id=\"priceTable\"");
  }

  /**
   * The price overview renders on the data-view pattern: page head with the UEX freshness chip, the
   * dropdown filters with their summaries, the add-filter popover with the boolean filters, the
   * grouping switch, the legend and the hidden matrix card.
   */
  @Test
  @WithMockUser
  void getMatrixOverview_rendersTheDataViewPattern() throws Exception {
    when(backendApiClient.get(eq("/api/v1/material-categories/trading"), anyTypeRef()))
        .thenReturn(
            List.of(
                new TradingCategoryDto(METAL, "Metal", 0),
                new TradingCategoryDto(ALLOY, "Alloy", 1)));
    when(backendApiClient.getCached(eq(CachedCatalog.MATERIALS_MATRIX), anyTypeRef()))
        .thenReturn(
            new PageResponse<>(
                List.of(matrixItem(UUID.randomUUID(), "Area18 TDD", "ArcCorp", "Area18")),
                0,
                100000,
                1,
                1,
                List.of()));
    when(backendApiClient.getCached(eq(CachedCatalog.TERMINALS), anyTypeRef()))
        .thenReturn(
            new PageResponse<>(
                List.of(
                    new TerminalDto(
                        UUID.fromString("0d6b3e1a-7c42-4f58-9a1e-3b5c7d9e2f40"),
                        "Area18 TDD",
                        null,
                        "Stanton",
                        "ArcCorp",
                        "Area18",
                        null,
                        true,
                        false,
                        false,
                        false,
                        true,
                        false,
                        Instant.now().minus(Duration.ofMinutes(14)),
                        null,
                        null,
                        null,
                        null,
                        null,
                        false)),
                0,
                10000,
                1,
                1,
                List.of()));

    String html =
        mockMvc
            .perform(get("/materials/overview").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\"[^>]*>Handel<")
        .containsPattern("<h1>Preis-Übersicht</h1>")
        .containsPattern("data-testid=\"uex-age\"[^>]*>UEX · vor 1[34] min<")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box")
        .doesNotContain("krtm-")
        .doesNotContain("btn--cta")
        .containsPattern("id=\"materialHeader\"[^>]*aria-controls=\"materialOptions\"")
        .containsPattern("id=\"systemHeader\"[^>]*aria-controls=\"systemOptions\"")
        .containsPattern("id=\"materialOptions\"[^>]*data-filter-transient")
        .containsPattern(
            "class=\"btn btn-ghost filter-toggle\"[^>]*data-testid=\"materials-filter-toggle\"")
        .doesNotContain("filter-add")
        .containsPattern(
            "class=\"filter-panel filter-popover__panel\"[^>]*id=\"materials-filter-panel\"")
        .contains("id=\"filterLoadingDock\"")
        .contains("id=\"filterAutoLoad\"")
        .contains("id=\"filterHasBuy\"")
        .contains(">Nur mit Einkaufsmöglichkeit<")
        .containsPattern(
            "<label class=\"krt-switch\"[^>]*>\\s*<input type=\"checkbox\" role=\"switch\""
                + " id=\"filterGroupByCategory\"")
        .containsPattern("<label for=\"categoryFilter\" class=\"visually-hidden\">Kategorie<")
        .containsPattern(
            "<select id=\"categoryFilter\"[^>]*data-testid=\"materials-filter-category\"")
        .containsPattern("<option value=\"\">Alle Kategorien</option>")
        .contains("<option value=\"" + METAL + "\">Metal</option>")
        .contains(
            "<option value=\""
                + ALLOY
                + "\">"
                + "\u00a0".repeat(SPACES_PER_LEVEL)
                + "Alloy</option>")
        .contains("data-testid=\"materials-matrix-legend\"")
        .contains(">bester Verkauf<")
        .contains(">bester Einkauf<")
        .containsPattern("id=\"tableContainer\" hidden")
        .containsPattern("id=\"matrixEmpty\" class=\"card card--flush\" hidden")
        .contains("data-label-selection-of=\"{0} von {1}\"")
        .contains("data-label-last-both=\"Zuletzt gemeldet: Verkauf {0}, Einkauf {1} aUEC je SCU\"")
        .contains("data-label-last-sell=\"Zuletzt gemeldet: Verkauf {0} aUEC je SCU\"")
        .contains("data-label-last-buy=\"Zuletzt gemeldet: Einkauf {0} aUEC je SCU\"")
        .containsPattern("id=\"matrixTable\" role=\"grid\"[^>]*aria-label=\"Preis-Übersicht\"")
        .contains("id=\"matrixCellHint\"")
        .containsPattern("class=\"mtx-hint\"[^>]*>[^<]*Gezeigt wird der UEX-Durchschnittspreis");
  }

  /**
   * Stubs the detail page's material and price list.
   *
   * @param material the material the backend returns
   * @param prices the price list the backend returns
   */
  private void stubDetail(MaterialDto material, List<MaterialPriceDto> prices) {
    when(backendApiClient.get(
            eq("/api/v1/materials/{id}"), eq(MaterialDto.class), eq(material.id())))
        .thenReturn(material);
    when(backendApiClient.get(
            eq("/api/v1/materials/{id}/prices?size=10000&sort=terminal.name,asc&page={page}"),
            anyTypeRef(),
            eq(material.id()),
            eq(0)))
        .thenReturn(new PageResponse<>(prices, 0, 10000, prices.size(), 1, List.of()));
  }

  /**
   * A catalogue material named Aluminum.
   *
   * @param id the material id
   * @param category the category, or {@code null}
   * @param illegal whether it is flagged illegal
   * @param volatileQt whether it is flagged volatile in quantum travel
   * @return the material
   */
  private static MaterialDto material(
      UUID id, MaterialCategoryDto category, boolean illegal, boolean volatileQt) {
    return new MaterialDto(
        id,
        "Aluminum",
        "RAW",
        "SCU",
        "Aluminum description",
        null,
        category,
        illegal,
        volatileQt,
        false,
        false,
        false,
        false,
        true,
        0L);
  }

  /**
   * One terminal price.
   *
   * @param terminal the terminal name
   * @param buy the purchase price, or {@code null}
   * @param sell the sale price, or {@code null}
   * @return the price
   */
  private static MaterialPriceDto price(String terminal, BigDecimal buy, BigDecimal sell) {
    return price(terminal, buy, sell, null);
  }

  /**
   * One terminal price with the time UEX last updated it.
   *
   * @param terminal the terminal name
   * @param buy the purchase price, or {@code null}
   * @param sell the sale price, or {@code null}
   * @param uexUpdatedAt the UEX update time, or {@code null}
   * @return the price
   */
  private static MaterialPriceDto price(
      String terminal, BigDecimal buy, BigDecimal sell, Instant uexUpdatedAt) {
    return new MaterialPriceDto(
        UUID.randomUUID(),
        terminal,
        buy,
        sell,
        100L,
        200L,
        4,
        4,
        null,
        null,
        null,
        null,
        null,
        null,
        uexUpdatedAt,
        buy,
        sell);
  }

  /**
   * The UEX age cell of one terminal row of the rendered detail table.
   *
   * @param html the rendered page
   * @param terminal the terminal whose row is wanted
   * @return the markup from the row's age cell to the end of that row
   */
  private static String cellOf(String html, String terminal) {
    int row = html.indexOf("data-terminal=\"" + terminal + "\"");
    assertThat(row).as("row of %s", terminal).isNotNegative();
    int cell = html.indexOf("data-testid=\"material-price-uex-age\"", row);
    int start = html.lastIndexOf("<td", cell);
    return html.substring(start, html.indexOf("</tr>", cell));
  }

  /**
   * One price-matrix row placing a terminal of the material on a planet and in a city.
   *
   * @param materialId the material
   * @param terminal the terminal name
   * @param planet the planet
   * @param city the city
   * @return the matrix row
   */
  private static MaterialMatrixItemDto matrixItem(
      UUID materialId, String terminal, String planet, String city) {
    return new MaterialMatrixItemDto(
        materialId,
        "Aluminum",
        false,
        false,
        false,
        null,
        UUID.randomUUID(),
        terminal,
        terminal,
        "Stanton",
        new BigDecimal("80"),
        new BigDecimal("89.6"),
        city,
        null,
        null,
        planet,
        false,
        true,
        true);
  }

  /**
   * A terminal on the starmap carries the symbol to its trade, and the head links the places to
   * sell or buy only for a side of the trade that has a price there.
   */
  @Test
  @WithMockUser
  void getMaterialDetail_linksItsTerminalsOnTheStarmap() throws Exception {
    UUID id = UUID.randomUUID();
    UUID place = UUID.randomUUID();
    MaterialMatrixItemDto terminal = matrixItem(id, "Area18 TDD", "ArcCorp", "Area18");
    stubDetail(
        material(id, null, false, false),
        List.of(price("Area18 TDD", null, new BigDecimal("89.6"))));
    when(backendApiClient.getCached(eq(CachedCatalog.MATERIALS_MATRIX), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(terminal), 0, 100000, 1, 1, List.of()));

    assertThat(detailPage(id)).doesNotContain(StarmapPlaces.SYMBOL, "material-map-");

    StarmapPlaces.showTerminal(backendApiClient, place, terminal.terminalId());

    assertThat(detailPage(id))
        .contains(
            StarmapPlaces.link(place, "trade"),
            "href=\"/starmap?commodity=" + id + "&amp;side=SELL\"",
            "Verkaufsorte auf der Karte")
        .doesNotContain("material-map-buy");
  }

  private String detailPage(UUID id) throws Exception {
    return mockMvc
        .perform(get("/materials/" + id).locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
