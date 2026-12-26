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

package de.greluc.krt.profit.basetool.frontend.refinery.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.RefiningMethodDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.SquadronReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryGoodDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderCountsDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderListDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderProvenanceDto;
import de.greluc.krt.profit.basetool.frontend.support.StarmapPlaces;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the refinery list on the list pattern (REQ-UI-027, REQ-REFINERY-019): page head with one
 * primary action, the run segment with counters, search and own-orders switch, the yield / refinery
 * / done / owner / unit columns with a progress bar, ready rows marked and storable, and the empty
 * state.
 */
@SpringBootTest
class RefineryOrdersListPatternRenderTest {

  /** The viewing member, owner of every order below. */
  private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0000-00000000aaaa");

  /** Id of the order whose end has passed. */
  private static final UUID READY_ID = UUID.fromString("00000000-0000-0000-0000-000000001042");

  /** Id of the order still running. */
  private static final UUID RUNNING_ID = UUID.fromString("00000000-0000-0000-0000-000000001051");

  private static final String COUNTS = "/api/v1/refinery-orders/counts?onlyMine={onlyMine}";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  /**
   * Renders {@code /refinery-orders} in German as the viewer, with the given page from the backend.
   *
   * @param page the page every list call returns, except a ready call, which gets the ready order
   * @param query the query string, without {@code ?}
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(
      @NotNull PageResponse<RefineryOrderListDto> page, @NotNull String query) throws Exception {
    stubLists(page);
    return perform(query);
  }

  /**
   * Stubs every list call to return {@code page}, except a ready call, which gets the ready order.
   *
   * @param page the page every non-ready list call returns
   */
  private void stubLists(@NotNull PageResponse<RefineryOrderListDto> page) {
    when(backendApiClient.get(eq(COUNTS), eq(RefineryOrderCountsDto.class), anyBoolean()))
        .thenReturn(
            new RefineryOrderCountsDto(
                page.totalElements(), page.totalElements() > 0 ? 1 : 0, 0, page.totalElements()));
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(page);
    when(backendApiClient.get(contains("?page={page}"), anyTypeRef(), any(Object[].class)))
        .thenReturn(page);
    when(backendApiClient.get(contains("ready=true"), anyTypeRef(), any(Object[].class)))
        .thenReturn(onlyOrder(order(READY_ID, 120, 60, "Quantanium-Erz", "Quantanium", true)));
  }

  /**
   * Renders {@code /refinery-orders} in German as the viewer against the stubs already in place.
   *
   * @param query the query string, without {@code ?}
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String perform(@NotNull String query) throws Exception {
    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    return mockMvc
        .perform(
            get("/refinery-orders?" + query)
                .locale(Locale.GERMAN)
                .with(oidcLogin().idToken(token -> token.subject(VIEWER.toString()))))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * A material of the catalogue.
   *
   * @param name the material name
   * @return the material
   */
  private static @NotNull MaterialDto material(@NotNull String name) {
    return new MaterialDto(
        UUID.randomUUID(),
        name,
        null,
        "SCU",
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        1L);
  }

  /**
   * An open order of the viewer that started {@code startedMinutesAgo} minutes ago.
   *
   * @param id the order id
   * @param startedMinutesAgo minutes since the start
   * @param durationMinutes the run's duration
   * @param ore the input material name
   * @param refined the output material name
   * @param canEdit whether the backend lets the viewer edit the order
   * @return the order
   */
  private static @NotNull RefineryOrderListDto order(
      @NotNull UUID id,
      long startedMinutesAgo,
      long durationMinutes,
      @NotNull String ore,
      @NotNull String refined,
      boolean canEdit) {
    RefineryGoodDto good =
        new RefineryGoodDto(
            UUID.randomUUID(), material(ore), 2300, material(refined), 1840, 812, 0);
    return new RefineryOrderListDto(
        id,
        new UserReferenceDto(VIEWER, "greluc", null, "greluc", 0),
        new LocationDto(UUID.randomUUID(), "ARC-L1 Wide Forest Station", null, false, false, 1L),
        null,
        Instant.now().minus(startedMinutesAgo, ChronoUnit.MINUTES),
        durationMinutes,
        0d,
        0d,
        0d,
        0d,
        new RefiningMethodDto(UUID.randomUUID(), "Dinyx Solventation", null, null, 3, 1, 1),
        "OPEN",
        List.of(good),
        null,
        1L,
        canEdit,
        null);
  }

  /**
   * The two open orders as the backend lists them by end: the ready one, then the running one.
   *
   * @return the page holding both
   */
  private static @NotNull PageResponse<RefineryOrderListDto> twoOpenOrders() {
    return new PageResponse<>(
        List.of(
            order(READY_ID, 120, 60, "Quantanium-Erz", "Quantanium", true),
            order(RUNNING_ID, 10, 200, "Taranite-Erz", "Taranite", true)),
        0,
        50,
        2L,
        1,
        List.of());
  }

  /**
   * One order alone, as the backend answers a filtered request.
   *
   * @param order the order
   * @return the page holding it
   */
  private static @NotNull PageResponse<RefineryOrderListDto> onlyOrder(
      @NotNull RefineryOrderListDto order) {
    return new PageResponse<>(List.of(order), 0, 50, 1L, 1, List.of());
  }

  /**
   * Every row names its owning unit, so the own orders show where each one belongs whatever unit is
   * selected (REQ-ORG-032): the unit's shorthand, or a muted dash for an order without a unit.
   */
  @Test
  void marksEveryRowWithItsUnit() throws Exception {
    RefineryOrderListDto withoutUnit =
        order(READY_ID, 120, 60, "Quantanium-Erz", "Quantanium", true);
    RefineryOrderListDto inHel =
        new RefineryOrderListDto(
            RUNNING_ID,
            withoutUnit.owner(),
            withoutUnit.location(),
            null,
            withoutUnit.startedAt(),
            withoutUnit.durationMinutes(),
            0d,
            0d,
            0d,
            0d,
            withoutUnit.refiningMethod(),
            "OPEN",
            withoutUnit.goods(),
            new SquadronReferenceDto(UUID.randomUUID(), "Hel", "HEL"),
            1L,
            true,
            null);

    String html =
        render(new PageResponse<>(List.of(withoutUnit, inHel), 0, 50, 2L, 1, List.of()), "");

    assertThat(html)
        .contains(">Einheit<")
        .containsPattern(
            "data-testid=\"refinery-order-unit\"[^>]*>\\s*<span class=\"squadron-badge\""
                + "\\s+title=\"Hel\">HEL</span>")
        .containsPattern(
            "data-testid=\"refinery-order-unit\"[^>]*>\\s*"
                + "<span class=\"squadron-badge squadron-badge-muted\">");
  }

  /** The list renders on the pattern: head, segment with counters, columns, ready row first. */
  @Test
  void rendersTheListPattern() throws Exception {
    String html = render(twoOpenOrders(), "");
    String main = html.substring(html.indexOf("<main"), html.indexOf("</main>"));

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\"[^>]*>Logistik<")
        .containsPattern("<h1>Raffinerie</h1>")
        .contains("data-testid=\"refinery-create-link\"")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box");
    assertThat(main).doesNotContainPattern("class=\"[^\"]*krtm-").doesNotContain(">Staffel<");
    assertThat(html.split("btn--cta", -1)).hasSize(2);
    assertThat(html)
        .contains("data-testid=\"segment-view-running\"")
        .contains("data-testid=\"segment-view-ready\"")
        .contains("data-testid=\"segment-view-completed\"")
        .contains("data-testid=\"segment-view-all\"")
        .containsPattern("name=\"view\" value=\"RUNNING\" checked=\"checked\"")
        .containsPattern("class=\"krt-segmented__count\">2<")
        .containsPattern("class=\"krt-segmented__count\">1<")
        .contains("data-testid=\"toolbar-search\"")
        .contains("id=\"refinery-only-mine\"");
    assertThat(html)
        .contains("class=\"data-table data-table--stack refinery-table\"")
        .contains(">Ausbeute<")
        .contains(">Fertig<")
        .doesNotContain("colspan")
        .containsPattern(
            "class=\"row-link\"[^>]*href=\"/refinery-orders/00000000-0000-0000-0000-000000001042\"")
        .contains("Quantanium 18,4 SCU")
        .contains("#1042")
        .contains("Quantanium-Erz 2.300 Units")
        .contains("Dinyx Solventation")
        .contains("abholbereit seit 1 h")
        .contains("class=\"meter refinery-meter\"")
        .contains("meter__fill--success");
    assertThat(html.indexOf("#1042"))
        .as("the rows keep the backend's by-end order")
        .isLessThan(html.indexOf("#1051"));
    assertThat(html)
        .containsPattern(
            "refinery-row--ready\"[^>]*data-state=\"READY\"|data-state=\"READY\"[^>]*refinery-row--ready")
        .contains("href=\"/refinery-orders/00000000-0000-0000-0000-000000001042?store=open\"")
        .containsPattern(
            "href=\"/refinery-orders/00000000-0000-0000-0000-000000001051\\?store=open\"[^>]*hidden=\"hidden\"");
  }

  /**
   * A closed order of the viewer with its provenance.
   *
   * @param id the order id
   * @param status the backend status
   * @param provenance the provenance
   * @return the order
   */
  private static @NotNull RefineryOrderListDto closedOrder(
      @NotNull UUID id, @NotNull String status, @NotNull RefineryOrderProvenanceDto provenance) {
    RefineryOrderListDto base = order(id, 300, 60, "Gold-Erz", "Gold", true);
    return new RefineryOrderListDto(
        base.id(),
        base.owner(),
        base.location(),
        null,
        base.startedAt(),
        base.durationMinutes(),
        0d,
        0d,
        0d,
        0d,
        base.refiningMethod(),
        status,
        base.goods(),
        null,
        1L,
        true,
        provenance);
  }

  /**
   * A client's order carries its info chip; a pickup without store reads „Abgeholt" via the client,
   * one with a store stays „Abgeschlossen", and a web order has no chip (REQ-REFINERY-027, -028).
   */
  @Test
  void rendersTheClientChipAndThePickup() throws Exception {
    Instant at = Instant.now().minus(30, ChronoUnit.MINUTES);
    UUID pickedUpId = UUID.fromString("00000000-0000-0000-0000-00000000a0c1");
    UUID storedId = UUID.fromString("00000000-0000-0000-0000-00000000a0c2");
    UUID webId = UUID.fromString("00000000-0000-0000-0000-00000000a0c3");
    PageResponse<RefineryOrderListDto> page =
        new PageResponse<>(
            List.of(
                closedOrder(
                    pickedUpId,
                    "COMPLETED",
                    new RefineryOrderProvenanceDto(
                        "VerseKit", "VerseKit", at, at, "VerseKit", null)),
                closedOrder(
                    storedId,
                    "COMPLETED",
                    new RefineryOrderProvenanceDto("VerseKit", null, at, at, "VerseKit", at)),
                closedOrder(
                    webId,
                    "COMPLETED",
                    new RefineryOrderProvenanceDto(null, null, at, null, null, at))),
            0,
            50,
            3L,
            1,
            List.of());

    String html = render(page, "view=COMPLETED");
    String pickedUpRow = row(html, "#a0c1");
    String storedRow = row(html, "#a0c2");
    String webRow = row(html, "#a0c3");

    assertThat(pickedUpRow)
        .containsPattern("class=\"chip chip--info\"[^>]*>VerseKit<")
        .contains("data-state=\"PICKED_UP\"")
        .containsPattern("data-testid=\"refinery-picked-up\"[^>]*>Abgeholt<")
        .contains(">via VerseKit<");
    assertThat(storedRow)
        .contains("chip--info")
        .contains("data-state=\"COMPLETED\"")
        .doesNotContain(">Abgeholt<")
        .contains(">via VerseKit<");
    assertThat(webRow).doesNotContain("chip--info").doesNotContain("via ");
  }

  /**
   * A picked-up order the member reopened or canceled reads by its status again, without „via
   * <client>" (REQ-REFINERY-028).
   */
  @Test
  void aReopenedOrCanceledPickupDropsTheViaClient() throws Exception {
    Instant at = Instant.now().minus(30, ChronoUnit.MINUTES);
    RefineryOrderProvenanceDto pickedUp =
        new RefineryOrderProvenanceDto("VerseKit", null, at, at, "VerseKit", null);
    PageResponse<RefineryOrderListDto> page =
        new PageResponse<>(
            List.of(
                closedOrder(
                    UUID.fromString("00000000-0000-0000-0000-00000000b0c1"), "OPEN", pickedUp),
                closedOrder(
                    UUID.fromString("00000000-0000-0000-0000-00000000b0c2"), "CANCELED", pickedUp)),
            0,
            50,
            2L,
            1,
            List.of());

    String html = render(page, "view=ALL");

    assertThat(row(html, "#b0c1")).doesNotContain("refinery-picked-up-via");
    assertThat(row(html, "#b0c2")).doesNotContain("refinery-picked-up-via");
  }

  /**
   * Cuts the table row that holds {@code marker} out of the page.
   *
   * @param html the rendered page
   * @param marker text only that row holds
   * @return the row's HTML
   */
  private static @NotNull String row(@NotNull String html, @NotNull String marker) {
    int at = html.indexOf(marker);
    int start = html.lastIndexOf("<tr", at);
    return html.substring(start, html.indexOf("</tr>", at));
  }

  /** An order the backend does not let the viewer edit shows no store action, even when ready. */
  @Test
  void rowWithoutTheEditRightHasNoStoreAction() throws Exception {
    String html =
        render(onlyOrder(order(READY_ID, 120, 60, "Quantanium-Erz", "Quantanium", false)), "");

    assertThat(html)
        .contains("data-testid=\"refinery-order-row\"")
        .doesNotContain("data-refinery-store");
  }

  /** The default segment loads one order page and one aggregate count response. */
  @Test
  void runningSegmentFetchesOnePageByEndAndOneAggregateCount() throws Exception {
    render(twoOpenOrders(), "");

    String running =
        "/api/v1/refinery-orders/all?page={page}&size={size}&sort=endsAt,asc"
            + "&status=OPEN,IN_PROGRESS";
    verify(backendApiClient).get(eq(running), anyTypeRef(), eq(0), eq(50));
    verify(backendApiClient).get(eq(COUNTS), eq(RefineryOrderCountsDto.class), eq(false));
    verify(backendApiClient, never())
        .get(contains("/api/v1/refinery-orders/all?"), anyTypeRef(), any(), eq(1));
    verify(backendApiClient, never()).get(anyString(), anyTypeRef(), any(), eq(1000));
  }

  /** The ready segment asks the backend for the ready orders of the requested page and size. */
  @Test
  void readySegmentListsOnlyReadyOrders() throws Exception {
    String html = render(twoOpenOrders(), "view=READY&page=1&size=10");

    assertThat(html)
        .containsPattern("name=\"view\" value=\"READY\" checked=\"checked\"")
        .contains("#1042")
        .doesNotContain("#1051");
    verify(backendApiClient)
        .get(
            eq(
                "/api/v1/refinery-orders/all?page={page}&size={size}&sort=endsAt,asc"
                    + "&status=OPEN,IN_PROGRESS&ready=true"),
            anyTypeRef(),
            eq(1),
            eq(10));
  }

  /** The search is passed to the backend as {@code q} and the rows are its answer. */
  @Test
  void searchIsPassedToTheBackend() throws Exception {
    stubLists(twoOpenOrders());
    when(backendApiClient.get(contains("&q={q}"), anyTypeRef(), eq(0), eq(50), eq("taranite")))
        .thenReturn(onlyOrder(order(RUNNING_ID, 10, 200, "Taranite-Erz", "Taranite", true)));

    String html = perform("view=COMPLETED&onlyMine=true&q=taranite");

    assertThat(html).contains("#1051").doesNotContain("#1042");
    verify(backendApiClient)
        .get(
            eq(
                "/api/v1/refinery-orders/my-orders?page={page}&size={size}&sort=startedAt,desc"
                    + "&status=COMPLETED&q={q}"),
            anyTypeRef(),
            eq(0),
            eq(50),
            eq("taranite"));
    verify(backendApiClient).get(eq(COUNTS), eq(RefineryOrderCountsDto.class), eq(true));
  }

  /** A former status filter stays exact and is kept by the pagination links. */
  @Test
  void legacyStatusFilterStaysExact() throws Exception {
    String html = render(new PageResponse<>(List.of(), 0, 50, 0L, 0, List.of()), "status=CANCELED");

    assertThat(html).containsPattern("name=\"view\" value=\"ALL\" checked=\"checked\"");
    verify(backendApiClient, atLeastOnce())
        .get(contains("&status=CANCELED"), anyTypeRef(), any(Object[].class));
  }

  /** An empty segment shows the empty state, not a table. */
  @Test
  void rendersTheEmptyState() throws Exception {
    String html = render(new PageResponse<>(List.of(), 0, 1000, 0L, 0, List.of()), "");

    assertThat(html)
        .contains("data-testid=\"empty-state\"")
        .contains("Keine Raffinerieaufträge")
        .doesNotContain("refinery-table")
        .doesNotContain("colspan");
  }

  /** An order links its refinery on the starmap, and none the starmap does not show. */
  @Test
  void anOrderLinksItsRefineryOnTheStarmap() throws Exception {
    RefineryOrderListDto order = order(RUNNING_ID, 10, 200, "Taranite-Erz", "Taranite", true);

    assertThat(render(onlyOrder(order), "")).doesNotContain(StarmapPlaces.SYMBOL);

    StarmapPlaces.show(backendApiClient, order.location().id());

    assertThat(render(onlyOrder(order), ""))
        .contains(StarmapPlaces.link(order.location().id(), "stock"));
  }
}
