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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.model.MissionReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryGoodDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderProvenanceDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderStatus;
import de.greluc.krt.profit.basetool.frontend.support.LayoutResponses;
import de.greluc.krt.profit.basetool.frontend.support.StarmapPlaces;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the refinery-order detail on the form pattern (REQ-UI-027): a back-link head with the
 * run's status badge, five numbered sections with the computed end, the status card with its steps,
 * profit and the store action as the one primary action of a ready run, the assignment card, and
 * the save bar as an outline action.
 */
@SpringBootTest
class RefineryOrderDetailPatternRenderTest {

  /** The owner of the order, who views it. */
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000bbbb");

  /** A member who neither owns the order nor holds the logistician capability. */
  private static final UUID OTHER_MEMBER = UUID.fromString("00000000-0000-0000-0000-00000000cccc");

  /** The order under test. */
  private static final UUID ORDER_ID = UUID.fromString("00000000-0000-0000-0000-000000001042");

  private static final UUID REFINERY = UUID.fromString("00000000-0000-0000-0000-000000001043");

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  /** Builds the MockMvc and stubs the layout read. */
  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(backendApiClient.get(LayoutResponses.PATH, LayoutContextLoader.MeLayoutResponse.class))
        .thenReturn(LayoutResponses.capabilities(true, true, true));
  }

  /**
   * A member token for the owner.
   *
   * @return the authentication
   */
  private static @NotNull OAuth2AuthenticationToken ownerToken() {
    return memberToken(OWNER);
  }

  /**
   * A member token for a user.
   *
   * @param subject the user's id
   * @return the authentication
   */
  private static @NotNull OAuth2AuthenticationToken memberToken(@NotNull UUID subject) {
    OidcIdToken idToken =
        new OidcIdToken(
            "token-value",
            Instant.now(),
            Instant.now().plusSeconds(3600),
            Map.of(IdTokenClaimNames.SUB, subject.toString(), "preferred_username", "member"));
    OidcUser user =
        new DefaultOidcUser(
            Collections.singletonList(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")), idToken);
    return new OAuth2AuthenticationToken(user, user.getAuthorities(), "keycloak");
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
   * Stubs the order read and renders the detail page in German.
   *
   * @param status the order status
   * @param startedAt the start of the run, or {@code null}
   * @param durationMinutes the duration, or {@code null}
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(
      @NotNull RefineryOrderStatus status,
      @Nullable Instant startedAt,
      @Nullable Long durationMinutes)
      throws Exception {
    return render(status, startedAt, durationMinutes, null);
  }

  /**
   * Stubs the order read with its provenance and renders the detail page in German.
   *
   * @param status the order status
   * @param startedAt the start of the run, or {@code null}
   * @param durationMinutes the duration, or {@code null}
   * @param provenance the order's provenance, or {@code null}
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(
      @NotNull RefineryOrderStatus status,
      @Nullable Instant startedAt,
      @Nullable Long durationMinutes,
      @Nullable RefineryOrderProvenanceDto provenance)
      throws Exception {
    return render(status, startedAt, durationMinutes, provenance, ownerToken());
  }

  /**
   * Stubs the order read with its provenance and renders the detail page in German for a viewer.
   *
   * @param status the order status
   * @param startedAt the start of the run, or {@code null}
   * @param durationMinutes the duration, or {@code null}
   * @param provenance the order's provenance, or {@code null}
   * @param viewer the member who opens the page
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(
      @NotNull RefineryOrderStatus status,
      @Nullable Instant startedAt,
      @Nullable Long durationMinutes,
      @Nullable RefineryOrderProvenanceDto provenance,
      @NotNull OAuth2AuthenticationToken viewer)
      throws Exception {
    RefineryGoodDto good =
        new RefineryGoodDto(
            UUID.randomUUID(),
            material("Quantanium-Erz"),
            2300,
            material("Quantanium"),
            1840,
            812,
            null);
    RefineryOrderDto order =
        new RefineryOrderDto(
            ORDER_ID,
            new UserReferenceDto(OWNER, "greluc", null, "greluc", 0),
            new LocationDto(REFINERY, "ARC-L1 Wide Forest Station", null, false, false, 1L),
            new MissionReferenceDto(UUID.randomUUID(), "Quantanium-Abbau", "ACTIVE", null),
            startedAt,
            durationMinutes,
            118200d,
            7500d,
            612000d,
            486300d,
            null,
            List.of(good),
            status,
            null,
            3L,
            null,
            null,
            null,
            provenance);
    when(backendApiClient.get(
            eq("/api/v1/refinery-orders/{id}"), eq(RefineryOrderDto.class), eq(ORDER_ID)))
        .thenReturn(order);
    return mockMvc
        .perform(
            get("/refinery-orders/" + ORDER_ID).locale(Locale.GERMAN).with(authentication(viewer)))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /** A ready run: badge, sections, steps, profit, store as the primary action, outline save. */
  @Test
  void readyRunRendersTheFormPattern() throws Exception {
    String html = render(RefineryOrderStatus.OPEN, Instant.now().minus(3, ChronoUnit.HOURS), 60L);
    String main = html.substring(html.indexOf("<main"), html.indexOf("</main>"));

    assertThat(main)
        .contains("data-testid=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\" href=\"/refinery-orders\"")
        .contains("<h1>Auftrag #1042</h1>")
        .containsPattern("class=\"status-badge status-active\"[^>]*>Abholbereit<")
        .doesNotContain("hud-box")
        .doesNotContain("class=\"greeting");
    assertThat(main.split("class=\"form-section\"", -1)).hasSize(6);
    assertThat(main)
        .contains("class=\"form-layout card rod-form\"")
        .contains("1 · Raffinerie")
        .contains("2 · Zeit")
        .contains("3 · Materialien")
        .contains("4 · Finanzen")
        .contains("id=\"endsAtDisplay\" class=\"field-computed\"")
        .contains("· berechnet")
        .contains("class=\"rod-good rod-good--head\"")
        .contains("id=\"inputMaterialId_0\"")
        .contains("id=\"outputQuantity_0\"");
    assertThat(main)
        .contains("class=\"card card--accent rod-status\"")
        .contains("class=\"ablauf rod-steps\"")
        .containsPattern("class=\"step step--done\"")
        .containsPattern("class=\"step step--now\"")
        .contains("Verkauf 612.000 – Kosten 125.700")
        .contains("Zugeordnet")
        .contains("Quantanium-Abbau")
        .contains("Besitzer greluc");
    assertThat(main)
        .containsPattern("class=\"btn btn--cta rod-store\"\\s+data-trigger=\"rod-open-store\"")
        .doesNotContainPattern("rod-store\"[^>]*hidden=\"hidden\"")
        .contains("class=\"form-actions--sticky\"")
        .contains("class=\"btn btn-outline\" data-testid=\"refinery-save\"")
        .contains("id=\"refineryCancelForm\"")
        .contains("overflow-menu__item--danger");
    String outsideDialog = main.substring(0, main.indexOf("id=\"storeModal\""));
    assertThat(outsideDialog.split("btn--cta", -1)).hasSize(2);
    assertThat(outsideDialog).doesNotContainPattern("class=\"[^\"]*krtm-");
  }

  /**
   * The owner adds goods from an outline button below the list and from a compact one in the
   * section head, both with the plus icon and the full label as accessible name (REQ-UI-036).
   */
  @Test
  void theOwnerAddsGoodsBelowTheListAndFromTheSectionHead() throws Exception {
    String html = render(RefineryOrderStatus.OPEN, null, null);
    String main = html.substring(html.indexOf("<main"), html.indexOf("</main>"));

    assertThat(main)
        .containsPattern(
            "class=\"btn btn-outline btn-xs\" data-testid=\"refinery-detail-add-material-head\""
                + "[^>]*aria-label=\"Material hinzufügen\"[^>]*>\\s*<svg class=\"krt-icon\"[^>]*>"
                + "<use href=\"#krt-icon-plus\"[^<]*</svg> <span>Material</span>")
        .containsPattern(
            "class=\"btn btn-outline btn-add-line\" data-testid=\"refinery-detail-add-material\""
                + "[^>]*>\\s*<svg class=\"krt-icon\"[^>]*><use href=\"#krt-icon-plus\"[^<]*</svg>"
                + " <span>Material hinzufügen</span>")
        .doesNotContain("btn-ghost rod-add");
    assertThat(main.split("data-trigger=\"rod-add-material\"", -1)).hasSize(3);
  }

  /** A member who may not edit the order sees no add button for its goods (REQ-UI-036). */
  @Test
  void aMemberWithoutTheEditRightSeesNoAddButton() throws Exception {
    String html = render(RefineryOrderStatus.OPEN, null, null, null, memberToken(OTHER_MEMBER));

    assertThat(html)
        .contains("3 · Materialien")
        .doesNotContain("data-trigger=\"rod-add-material\"");
  }

  /** A running run keeps the store action hidden until its end and shows the running badge. */
  @Test
  void runningRunHidesTheStoreAction() throws Exception {
    String html =
        render(RefineryOrderStatus.IN_PROGRESS, Instant.now().minus(10, ChronoUnit.MINUTES), 120L);

    assertThat(html)
        .containsPattern("class=\"status-badge status-planned\"[^>]*>L\u00e4uft<")
        .containsPattern("class=\"btn btn--cta rod-store\"[^>]*hidden=\"hidden\"")
        .contains("data-ready-at=");
  }

  /**
   * The page carries the hidden notice a client's delete reveals, with its link to the list
   * (REQ-XCH-055).
   */
  @Test
  void thePageCarriesTheHiddenDeletedNoticeWithTheLinkToTheList() throws Exception {
    String html = render(RefineryOrderStatus.OPEN, null, null);

    assertThat(html)
        .containsPattern(
            "id=\"refinery-order-deleted\"[^>]*data-testid=\"refinery-order-deleted\"[^>]*hidden")
        .contains("Eine verbundene Anwendung hat diesen Auftrag gelöscht.")
        .containsPattern("href=\"/refinery-orders\">Zur Auftragsliste<");
  }

  /** A stored run shows the completed steps and offers neither storing nor canceling. */
  @Test
  void storedRunOffersNoStoreOrCancel() throws Exception {
    String html = render(RefineryOrderStatus.COMPLETED, null, null);

    assertThat(html)
        .containsPattern("class=\"status-badge status-completed\"[^>]*>Eingelagert<")
        .doesNotContain("data-trigger=\"rod-open-store\"")
        .doesNotContain("id=\"refineryCancelForm\"");
  }

  /**
   * A client's pickup without store reads „Abgeholt" in the badge and the last step, names the
   * client beside the badge and in the assigned card, and a web edit shows as the last change
   * (REQ-REFINERY-027, REQ-REFINERY-028).
   */
  @Test
  void aPickedUpClientOrderShowsTheChipAndAbgeholt() throws Exception {
    Instant pickup = Instant.now().minus(20, ChronoUnit.MINUTES);
    String html =
        render(
            RefineryOrderStatus.COMPLETED,
            Instant.now().minus(3, ChronoUnit.HOURS),
            60L,
            new RefineryOrderProvenanceDto(
                "VerseKit", null, Instant.now(), pickup, "VerseKit", null));
    String head =
        html.substring(
            html.indexOf("data-testid=\"page-head\""),
            html.indexOf("id=\"refinery-order-results\""));

    assertThat(head)
        .containsPattern("class=\"status-badge status-completed\"[^>]*>Abgeholt<")
        .containsPattern("class=\"chip chip--info\"[^>]*>VerseKit<");
    assertThat(html)
        .containsPattern(
            "data-testid=\"refinery-step-closed\"[\\s\\S]*?>Abgeholt<[\\s\\S]*?>via VerseKit<")
        .contains("Erstellt von VerseKit")
        .containsPattern("Zuletzt ge\u00e4ndert: Web, \\d\\d\\.\\d\\d\\. \\d\\d:\\d\\d")
        .doesNotContain("data-trigger=\"rod-open-store\"");
  }

  /** A web order shows no chip, „Erstellt von Web", and a stored pickup stays „Eingelagert". */
  @Test
  void aWebOrderShowsNoChipAndAStoredPickupStaysEingelagert() throws Exception {
    Instant at = Instant.now().minus(20, ChronoUnit.MINUTES);
    String html =
        render(
            RefineryOrderStatus.COMPLETED,
            null,
            null,
            new RefineryOrderProvenanceDto(null, "VerseKit", at, at, "VerseKit", at));

    assertThat(html)
        .doesNotContain("chip chip--info")
        .containsPattern("class=\"status-badge status-completed\"[^>]*>Eingelagert<")
        .contains("Erstellt von Web")
        .contains("Zuletzt ge\u00e4ndert: VerseKit,");
  }

  /**
   * A picked-up order the member reopened reads by its run again, without \u201evia <client>"
   * (REQ-REFINERY-028).
   */
  @Test
  void aReopenedPickupDropsTheViaClient() throws Exception {
    Instant pickup = Instant.now().minus(20, ChronoUnit.MINUTES);
    String html =
        render(
            RefineryOrderStatus.IN_PROGRESS,
            Instant.now().minus(10, ChronoUnit.MINUTES),
            120L,
            new RefineryOrderProvenanceDto("VerseKit", null, pickup, pickup, "VerseKit", null));

    assertThat(html)
        .containsPattern("class=\"status-badge status-planned\"[^>]*>L\u00e4uft<")
        .doesNotContain("refinery-picked-up-via");
  }

  /** The order links its refinery on the starmap once the starmap shows it. */
  @Test
  void theRefineryLinksToTheStarmap() throws Exception {
    assertThat(render(RefineryOrderStatus.OPEN, Instant.now(), 60L))
        .doesNotContain(StarmapPlaces.SYMBOL);

    StarmapPlaces.show(backendApiClient, REFINERY);

    assertThat(render(RefineryOrderStatus.OPEN, Instant.now(), 60L))
        .contains(StarmapPlaces.link(REFINERY, "stock"));
  }
}
