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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.named;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.noValues;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.loadout.model.CircleLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.KeyValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotGroup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSumDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartOrigin;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipKeyValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SumState;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The lines and the window of the active loadouts in the unit overview (REQ-LOADOUT-033, -035). */
@SpringBootTest
class UnitLoadoutsMvcTest {

  private static final UUID TYPE = UUID.fromString("10ad0000-0000-4000-8000-000000000003");
  private static final UUID OTHER = UUID.fromString("10ad0000-0000-4000-8000-000000000006");
  private static final String PAGE = "/hangar/squadron/loadouts";
  private static final String READ = "/api/v1/loadouts/unit-ships";
  private static final String NOSE = "hardpoint_nose";

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void aLine_namesDamageAndShield_andWhatTheyRestOn() throws Exception {
    lines(
        new ShipKeyValuesDto(SHIP, false, true, keyValues()),
        new ShipKeyValuesDto(OTHER, true, false, nothing()));

    String html = render(get(PAGE).param("type", TYPE.toString()));
    String own = html.substring(0, html.indexOf("data-loadout-line=\"" + OTHER));
    String standard = html.substring(own.length());

    assertThat(own)
        .contains("data-loadout-line=\"" + SHIP + "\"")
        .contains("data-url=\"" + PAGE + "/" + SHIP + "\"")
        .containsPattern("DPS[^<]*</span> <strong>1.234</strong>")
        .contains("Geschätzt", "Unvollständig", "Teile veraltet")
        .doesNotContain("Kein aktives Loadout", "SCU");
    assertThat(standard)
        .contains("Kein aktives Loadout")
        .doesNotContain("Teile veraltet", "lo-phonebar__value");
  }

  @Test
  void theWindow_showsPartsQualitiesAndValues_andNothingPrivate() throws Exception {
    opens(circle(false));

    assertThat(render(get(PAGE + "/" + SHIP)))
        .containsPattern("(?s)id=\"loadout-slot-" + NOSE + "\".*Qualität: Emitter.*>640<")
        .containsOnlyOnce(" data-slot=\"" + NOSE + "\"")
        .contains("Constellation Andromeda")
        .contains("id=\"loadout-only-deviations\"")
        .doesNotContain("Hergestellt", "erkul", "Notiz", "data-testid=\"loadout-window-standard\"")
        .doesNotContain("data-testid=\"loadout-value-report-open\"");
  }

  @Test
  void withoutAnActiveLoadout_theWindowSaysThatTheDefaultOneIsShown() throws Exception {
    opens(circle(true));

    assertThat(render(get(PAGE + "/" + SHIP)))
        .contains("data-testid=\"loadout-window-standard\"")
        .contains("Gezeigt wird das Standard-Loadout");
  }

  @Test
  void aLoadoutOutOfReach_leavesOnlyTheNotice() throws Exception {
    for (int refused : List.of(403, 404)) {
      doThrow(new BackendServiceException("refused", null, refused))
          .when(backendApiClient)
          .get(READ + "/{shipId}", CircleLoadoutDto.class, SHIP);
      assertThat(render(get(PAGE + "/" + SHIP)))
          .contains("data-loadout-gone")
          .doesNotContain("data-testid=\"loadout-row\"");
    }
  }

  private void lines(ShipKeyValuesDto... lines) {
    when(backendApiClient.get(
            startsWith(READ),
            ArgumentMatchers.<ParameterizedTypeReference<List<ShipKeyValuesDto>>>any(),
            eq(TYPE)))
        .thenReturn(List.of(lines));
  }

  private void opens(CircleLoadoutDto loadout) {
    when(backendApiClient.get(READ + "/{shipId}", CircleLoadoutDto.class, SHIP))
        .thenReturn(loadout);
  }

  private static KeyValuesDto keyValues() {
    return new KeyValuesDto(
        values(NOSE).damage().nominalDps(),
        null,
        new LoadoutSumDto<>(
            SumState.PARTIAL, 5000.0, List.of(), List.of(new SlotPartDto("shield", GUN))),
        null,
        200_000_000.0,
        new LoadoutSumDto<>(SumState.COMPLETE, 96.0, List.of(), List.of()));
  }

  private static KeyValuesDto nothing() {
    return new KeyValuesDto(null, null, null, null, null, null);
  }

  private static CircleLoadoutDto circle(boolean standard) {
    SharedSlotDto nose =
        new SharedSlotDto(
            NOSE,
            null,
            named(LoadoutSlotKind.WEAPON_GUN, null, SlotPosition.NOSE),
            LoadoutSlotGroup.WEAPONS,
            null,
            null,
            1,
            3,
            false,
            standard ? PartOrigin.DEFAULT : PartOrigin.ENTRY,
            GUN,
            false,
            standard
                ? null
                : new SharedEntryDto(GUN, false, false, LoadoutFitVerdict.FITS, List.of()),
            null,
            !standard);
    return new CircleLoadoutDto(
        SHIP,
        "Constellation Andromeda",
        standard,
        standard ? null : "4.8.0-live.1",
        null,
        List.of(nose),
        0,
        standard ? List.of() : List.of(new SlotQualityDto(NOSE, "Emitter", 1, false, 640)),
        new SharedCalculationDto("4.8.0-live.1", 2, Set.of(), values(NOSE), noValues()));
  }

  private String render(MockHttpServletRequestBuilder request) throws Exception {
    String html =
        mockMvc
            .perform(
                request
                    .header("X-Requested-With", "XMLHttpRequest")
                    .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).doesNotContain("??");
    return html;
  }
}
