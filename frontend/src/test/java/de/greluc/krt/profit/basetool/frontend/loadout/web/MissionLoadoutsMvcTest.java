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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.SHIP;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ChoosableLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.KeyValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSumDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionShipLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionUnitLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionUnitLoadoutRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.OwnShipChoiceDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipKeyValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SumState;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The loadouts of a mission's ships in its tab, on the crew board and in the window. */
@SpringBootTest
class MissionLoadoutsMvcTest {

  private static final UUID MISSION = UUID.fromString("10ad0000-0000-4000-8000-000000000011");
  private static final UUID ALPHA = UUID.fromString("10ad0000-0000-4000-8000-000000000012");
  private static final UUID BRAVO = UUID.fromString("10ad0000-0000-4000-8000-000000000013");
  private static final UUID CHOSEN = UUID.fromString("10ad0000-0000-4000-8000-000000000014");
  private static final String PAGE = "/missions/" + MISSION + "/loadouts";
  private static final String READ = "/api/v1/loadouts/missions/{missionId}";
  private static final String CHOICE = "/missions/" + MISSION + "/units/" + ALPHA + "/loadout";

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void aShip_standsInTheTableAndOnItsUnit_withWhatItsValuesRestOn() throws Exception {
    ships(ship(ALPHA, "Falke", line(), null), ship(BRAVO, "Distel", null, null));

    String html = render(get(PAGE));
    String table = html.substring(0, html.indexOf("data-loadout-line=\"" + ALPHA));

    assertThat(table)
        .contains("Falke", "Distel", "Constellation Andromeda", "Kein Loadout sichtbar")
        .contains("Geschätzt", "Unvollständig", "96 SCU")
        .containsOnlyOnce("data-url=\"" + PAGE + "/units/" + ALPHA + "\"")
        .doesNotContain("/units/" + BRAVO);
    assertThat(html.substring(table.length()))
        .contains("data-testid=\"loadout-line\"")
        .doesNotContain("data-loadout-line=\"" + BRAVO, "mission-loadout-choose");
  }

  @Test
  void theOwner_choosesOnTheirUnit_presetToTheActiveLoadout() throws Exception {
    ships(ship(ALPHA, "Falke", line(), own(null)));

    assertThat(render(get(PAGE)))
        .contains("Das aktive (Eskorte)", "data-version=\"3\"")
        .contains("Name, Notizen und Herkunft sehen sie nicht.")
        .doesNotContain("selected");
  }

  @Test
  void theChosenLoadout_isSelected() throws Exception {
    ships(ship(ALPHA, "Falke", line(), own(CHOSEN)));

    assertThat(render(get(PAGE)))
        .containsPattern("<option value=\"" + CHOSEN + "\"\\s+selected=\"selected\">Bergung<");
  }

  @Test
  void withoutShips_theTabSaysSo() throws Exception {
    ships();

    assertThat(render(get(PAGE))).contains("Keiner Einheit ist ein Schiff zugeteilt.");
  }

  @Test
  void outsideTheCircle_theRefusalReachesTheScript() throws Exception {
    when(backendApiClient.get(
            eq(READ),
            ArgumentMatchers.<ParameterizedTypeReference<List<MissionShipLoadoutDto>>>any(),
            eq(MISSION)))
        .thenThrow(new BackendServiceException("refused", null, 404));

    mockMvc.perform(signedIn(get(PAGE))).andExpect(status().isNotFound());
  }

  @Test
  void theChoice_isRelayedWithItsCounter_andSoIsItsRefusal() throws Exception {
    String api = "/api/v1/missions/{missionId}/units/{unitId}/loadout";
    MissionUnitLoadoutRequest request = new MissionUnitLoadoutRequest(CHOSEN, 3L);
    when(backendApiClient.put(api, request, MissionUnitLoadoutDto.class, MISSION, ALPHA))
        .thenReturn(new MissionUnitLoadoutDto(ALPHA, SHIP, CHOSEN, 4))
        .thenThrow(new BackendServiceException("stale", null, 409));
    String body = "{\"loadoutId\":\"%s\",\"choiceVersion\":3}".formatted(CHOSEN);

    mockMvc
        .perform(signedIn(put(CHOICE).contentType(MediaType.APPLICATION_JSON).content(body)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.choiceVersion").value(4));
    mockMvc
        .perform(signedIn(put(CHOICE).contentType(MediaType.APPLICATION_JSON).content(body)))
        .andExpect(status().isConflict());
  }

  private void ships(MissionShipLoadoutDto... ships) {
    when(backendApiClient.get(
            eq(READ),
            ArgumentMatchers.<ParameterizedTypeReference<List<MissionShipLoadoutDto>>>any(),
            eq(MISSION)))
        .thenReturn(List.of(ships));
  }

  private static MissionShipLoadoutDto ship(
      UUID unit, String name, ShipKeyValuesDto line, OwnShipChoiceDto own) {
    return new MissionShipLoadoutDto(unit, name, "Constellation Andromeda", line, own);
  }

  private static OwnShipChoiceDto own(UUID chosen) {
    return new OwnShipChoiceDto(
        chosen,
        3,
        List.of(
            new ChoosableLoadoutDto(SHIP, UUID.randomUUID(), "Eskorte", true),
            new ChoosableLoadoutDto(SHIP, CHOSEN, "Bergung", false)));
  }

  private static ShipKeyValuesDto line() {
    return new ShipKeyValuesDto(
        SHIP,
        false,
        false,
        new KeyValuesDto(
            values("hardpoint_nose").damage().nominalDps(),
            null,
            new LoadoutSumDto<>(
                SumState.PARTIAL, 5000.0, List.of(), List.of(new SlotPartDto("shield", GUN))),
            null,
            200_000_000.0,
            new LoadoutSumDto<>(SumState.COMPLETE, 96.0, List.of(), List.of())));
  }

  private static MockHttpServletRequestBuilder signedIn(MockHttpServletRequestBuilder request) {
    return request
        .header("X-Requested-With", "XMLHttpRequest")
        .with(csrf())
        .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_USER")));
  }

  private String render(MockHttpServletRequestBuilder request) throws Exception {
    String html =
        mockMvc
            .perform(signedIn(request))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).doesNotContain("??");
    return html;
  }
}
