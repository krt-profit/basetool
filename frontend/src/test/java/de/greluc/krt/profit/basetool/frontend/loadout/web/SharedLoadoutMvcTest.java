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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.GUN;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.LOADOUT;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.MISSILE;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.SHIP;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.named;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ComparableLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShareReportRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTakeOverRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartOrigin;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedLoadoutOwnerDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedLoadoutRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.TakeOverShipDto;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The page behind a loadout's code and its writes (REQ-LOADOUT-037, REQ-LOADOUT-038,
 * REQ-LOADOUT-039, REQ-LOADOUT-043).
 */
@SpringBootTest
class SharedLoadoutMvcTest {

  private static final UUID SHARE = UUID.randomUUID();
  private static final String CODE = "R1KQ-2M9X-0D";
  private static final String PAGE = "/loadouts/code/" + CODE;
  private static final String SHARED = "/api/v1/loadouts/shared";
  private static final UUID SHIP_TYPE = UUID.fromString("10ad0000-0000-4000-8000-000000000003");
  private static final UUID OWN = UUID.fromString("10ad0000-0000-4000-8000-000000000005");
  private static final UUID OWNER = UUID.fromString("10ad0000-0000-4000-8000-000000000004");

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    opens(shared(false, false, null));
    ships(new TakeOverShipDto(SHIP, "Ada", 2, false));
  }

  @Test
  void theCode_showsTheLoadoutWithItsPartsAndValues() throws Exception {
    assertThat(render(get(PAGE)))
        .contains("<h1>Geteiltes Loadout</h1>")
        .contains("Eskorte")
        .contains("Constellation Andromeda")
        .contains("Attrition-3 Repeater")
        .contains("Waffenplatz Nase")
        .contains("data-testid=\"loadout-values\"")
        .contains("data-testid=\"shared-loadout-quality\"")
        .contains("data-testid=\"loadout-only-deviations\"")
        .contains("data-testid=\"loadout-comparison\"")
        .doesNotContain("data-testid=\"loadout-compare-default\"")
        .doesNotContain("data-testid=\"loadout-difference\"")
        .contains("data-live-sync-topic=\"loadout-share:" + SHARE + "\"");
  }

  @Test
  void aVisitorWithoutALogin_isSentToTheLogin_andTheCodeIsNotRead() throws Exception {
    String login =
        mockMvc
            .perform(get(PAGE))
            .andExpect(status().is3xxRedirection())
            .andReturn()
            .getResponse()
            .getRedirectedUrl();

    assertThat(login).contains("/oauth2/authorization/keycloak");
    verifyNoInteractions(backendApiClient);
  }

  @Test
  void theDefaultLoadout_isTheFirstBasis_withoutAnotherRead() throws Exception {
    assertThat(render(get(PAGE)))
        .containsPattern("<option value=\"DEFAULT\"\\s+selected=\"selected\"\\s*>Standard-Loadout")
        .doesNotContain("Dieses Loadout ohne Fertigungsqualität")
        .doesNotContain("data-testid=\"loadout-basis-unavailable\"");
    verify(backendApiClient)
        .post(SHARED, new SharedLoadoutRequest(CODE, null), SharedLoadoutDto.class);
  }

  @Test
  void noComparison_isAChoiceOfItsOwn() throws Exception {
    assertThat(render(get(PAGE).param("compared", "false")))
        .contains("data-testid=\"loadout-comparison\"")
        .doesNotContainPattern("selected=\"selected\"\\s*>Standard-Loadout")
        .doesNotContain("data-testid=\"loadout-basis-unavailable\"");
  }

  @Test
  void anOwnLoadout_isABasis_namedWithItsShip() throws Exception {
    comparable();
    when(backendApiClient.post(SHARED, new SharedLoadoutRequest(CODE, OWN), SharedLoadoutDto.class))
        .thenReturn(shared(false, false, null, values("other_slot")));

    assertThat(render(get(PAGE).param("fragment", "share").param("basis", OWN.toString())))
        .containsPattern(
            "<option value=\"" + OWN + "\"\\s+selected=\"selected\"\\s*>Jagd \\(Bea\\)")
        .contains("data-testid=\"loadout-basis-assignment\"")
        .doesNotContain("data-testid=\"loadout-basis-unavailable\"");
  }

  @Test
  void anOwnLoadoutThatIsGone_leavesTheShareStanding_andSaysSo() throws Exception {
    when(backendApiClient.post(SHARED, new SharedLoadoutRequest(CODE, OWN), SharedLoadoutDto.class))
        .thenReturn(shared(false, false, null));

    assertThat(render(get(PAGE).param("basis", OWN.toString())))
        .contains("data-testid=\"loadout-basis-unavailable\"")
        .contains("Attrition-3 Repeater")
        .doesNotContain("data-testid=\"loadout-difference\"");
  }

  @Test
  void aBasisThatIsNone_isRefused() throws Exception {
    mockMvc
        .perform(get(PAGE).param("basis", "else").with(viewer("ROLE_USER")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void aMember_seesNeitherTheOwnerNorTheAdministratorsActions() throws Exception {
    assertThat(render(get(PAGE)))
        .doesNotContain("data-testid=\"shared-loadout-admin\"")
        .doesNotContain("data-testid=\"loadout-sharing-ban\"");
  }

  @Test
  void anAdministrator_seesTheOwnerAndCanEndTheShareOrBan() throws Exception {
    opens(shared(false, false, new SharedLoadoutOwnerDto(OWNER, "Moth", 2)));

    assertThat(render(get(PAGE)))
        .containsPattern("(?s)data-testid=\"shared-loadout-admin\".*Moth.*offene Meldungen: 2")
        .contains("data-testid=\"member-share-end\"")
        .contains("data-member-id=\"" + OWNER + "\"");
  }

  @Test
  void aCodeThatOpensNothing_losesTheSignal() throws Exception {
    when(backendApiClient.post(
            SHARED, new SharedLoadoutRequest(CODE, null), SharedLoadoutDto.class))
        .thenThrow(new BackendServiceException("not found", null, 404));

    String page =
        mockMvc
            .perform(get(PAGE).with(viewer("ROLE_USER")))
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(page)
        .contains("<h1>Code öffnen</h1>")
        .contains("<title>Code öffnen - ")
        .contains("Signal verloren")
        .contains("Dieser Code wurde widerrufen oder ist unbekannt.")
        .contains("data-testid=\"share-code-form\"")
        .contains("/js/sharing/open-code.js")
        .doesNotContain("Eskorte");
    assertThat(render(get(PAGE).param("fragment", "share")))
        .contains("Signal verloren")
        .contains("data-testid=\"share-code-form\"")
        .doesNotContain("<h1>");
  }

  @Test
  void anotherRefusalOfTheBackend_isNotShownAsALostSignal() throws Exception {
    when(backendApiClient.post(
            SHARED, new SharedLoadoutRequest(CODE, null), SharedLoadoutDto.class))
        .thenThrow(new BackendServiceException("too many", null, 429));

    String page =
        mockMvc
            .perform(get(PAGE).with(viewer("ROLE_USER")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(page).doesNotContain("Signal verloren");
  }

  @Test
  void aStaleEntry_blocksTakingOverAndSaysWhy() throws Exception {
    opens(shared(true, false, null));

    assertThat(render(get(PAGE)))
        .containsPattern("(?s)<button[^>]*data-testid=\"loadout-take-over-open\"[^>]*disabled");
  }

  @Test
  void withoutAShipOfTheType_takingOverIsBlocked() throws Exception {
    ships();

    assertThat(render(get(PAGE)))
        .containsPattern("(?s)<button[^>]*data-testid=\"loadout-take-over-open\"[^>]*disabled");
  }

  @Test
  void aFullShip_blocksTakingOver_onlyWithoutAnotherOne() throws Exception {
    TakeOverShipDto full = new TakeOverShipDto(UUID.randomUUID(), "Bea", 10, true);
    String blocked = "(?s)<button[^>]*data-testid=\"loadout-take-over-open\"[^>]*disabled";
    ships(full);
    assertThat(render(get(PAGE))).containsPattern(blocked);

    ships(full, new TakeOverShipDto(SHIP, "Ada", 2, false));
    assertThat(render(get(PAGE)))
        .contains("data-testid=\"loadout-take-over-open\"")
        .doesNotContainPattern(blocked);
  }

  @Test
  void everyRendering_bringsTheShipsTheLoadoutCanGoTo() throws Exception {
    ships(
        new TakeOverShipDto(SHIP, null, 2, false),
        new TakeOverShipDto(UUID.randomUUID(), "Bea", 10, true));

    for (String html : List.of(render(get(PAGE)), render(get(PAGE).param("fragment", "share")))) {
      assertThat(html)
          .containsPattern(
              "(?s)<template id=\"loadout-take-over-ships\">\\s*<option value=\""
                  + SHIP
                  + "\"\\s*>Constellation Andromeda</option>\\s*"
                  + "<option value=\"[^\"]+\"\\s+disabled=\"disabled\"\\s*>"
                  + "Bea \\(hat schon zehn Loadouts\\)</option>\\s*</template>");
    }
  }

  @Test
  void aDormantShare_showsNoPartsAndOffersNoCopy() throws Exception {
    opens(shared(false, true, null));

    assertThat(render(get(PAGE)))
        .contains("Eskorte")
        .contains("data-testid=\"shared-loadout-dormant\"")
        .contains("Dieses Loadout ist derzeit nicht verfügbar", "Der Code bleibt gültig.")
        .doesNotContain("data-testid=\"loadout-take-over-open\"")
        .doesNotContain("Attrition-3 Repeater")
        .doesNotContain("data-testid=\"loadout-values\"");
  }

  @Test
  void bothWrites_carryTheCodeOfTheAddressInTheBody() throws Exception {
    when(backendApiClient.post(
            SHARED + "/take-over",
            new LoadoutTakeOverRequest(CODE, SHIP, "Eskorte"),
            LoadoutDto.class))
        .thenReturn(
            new LoadoutDto(LOADOUT, "Eskorte", null, 1L, Instant.parse("2026-12-20T18:00:00Z")));

    send(post(PAGE + "/take-over"), "{\"shipId\":\"" + SHIP + "\",\"name\":\"Eskorte\"}")
        .andExpect(status().isCreated());
    send(post(PAGE + "/reports"), "{\"text\":\"Beleidigend\"}").andExpect(status().isNoContent());
    verify(backendApiClient)
        .post(SHARED + "/reports", new LoadoutShareReportRequest(CODE, "Beleidigend"), Void.class);
  }

  private void opens(SharedLoadoutDto shared) {
    when(backendApiClient.post(
            SHARED, new SharedLoadoutRequest(CODE, null), SharedLoadoutDto.class))
        .thenReturn(shared);
  }

  private void ships(TakeOverShipDto... ships) {
    when(backendApiClient.get(
            eq(SHARED + "/ships?shipTypeId={shipTypeId}"),
            ArgumentMatchers.<ParameterizedTypeReference<List<TakeOverShipDto>>>any(),
            eq(SHIP_TYPE)))
        .thenReturn(List.of(ships));
  }

  private void comparable() {
    when(backendApiClient.get(
            eq(SHARED + "/comparable?shipTypeId={shipTypeId}"),
            ArgumentMatchers.<ParameterizedTypeReference<List<ComparableLoadoutDto>>>any(),
            eq(SHIP_TYPE)))
        .thenReturn(List.of(new ComparableLoadoutDto(OWN, "Jagd", SHIP, "Bea")));
  }

  private static SharedLoadoutDto shared(
      boolean stale, boolean dormant, @Nullable SharedLoadoutOwnerDto owner) {
    return shared(stale, dormant, owner, null);
  }

  private static SharedLoadoutDto shared(
      boolean stale,
      boolean dormant,
      @Nullable SharedLoadoutOwnerDto owner,
      @Nullable LoadoutValuesDto basis) {
    SharedSlotDto nose =
        new SharedSlotDto(
            "hardpoint_nose",
            null,
            named(LoadoutSlotKind.WEAPON_GUN, null, SlotPosition.NOSE),
            LoadoutSlotGroup.WEAPONS,
            null,
            null,
            1,
            3,
            false,
            stale ? PartOrigin.STAND_IN : PartOrigin.ENTRY,
            GUN,
            false,
            new SharedEntryDto(
                stale ? MISSILE : GUN, stale, false, LoadoutFitVerdict.FITS, List.of()),
            null,
            !stale);
    return new SharedLoadoutDto(
        LOADOUT,
        SHARE,
        CODE,
        "Eskorte",
        SHIP_TYPE,
        "Constellation Andromeda",
        "4.8.0-live.1",
        dormant,
        null,
        dormant ? List.of() : List.of(nose),
        0,
        dormant
            ? null
            : new SharedCalculationDto(
                "4.8.0-live.1", 2, Set.of(), values("hardpoint_nose"), values("hardpoint_nose")),
        basis,
        owner);
  }

  private String render(MockHttpServletRequestBuilder request) throws Exception {
    String html =
        mockMvc
            .perform(request.with(viewer("ROLE_USER")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).doesNotContain("??");
    return html;
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
    return mockMvc.perform(
        request
            .header("X-Requested-With", "XMLHttpRequest")
            .with(viewer("ROLE_USER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static RequestPostProcessor viewer(String role) {
    return oidcLogin().authorities(new SimpleGrantedAuthority(role));
  }
}
