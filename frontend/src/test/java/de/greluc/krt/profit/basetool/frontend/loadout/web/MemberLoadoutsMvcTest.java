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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.PDC;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.RACK;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.SHIP;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.named;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.noValues;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.quality;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.slot;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOriginDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.loadout.model.Acquisition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.InspectedLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MemberLoadoutMarksDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MemberShipLoadoutsDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartOrigin;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutMark;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotQualityDto;
import java.time.Instant;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** A member's loadouts in the member hangar and in the window (REQ-LOADOUT-035, -036). */
@SpringBootTest
class MemberLoadoutsMvcTest {

  private static final UUID MEMBER = UUID.fromString("10ad0000-0000-4000-8000-000000000005");
  private static final UUID OTHER = UUID.fromString("10ad0000-0000-4000-8000-000000000006");
  private static final UUID TYPE = UUID.fromString("10ad0000-0000-4000-8000-000000000003");
  private static final String HANGAR = "/admin/members/" + MEMBER + "/hangar";
  private static final String WINDOW = HANGAR + "/ships/" + SHIP + "/loadouts";
  private static final String LOADOUTS = "/api/v1/loadouts/members/{memberId}";
  private static final String ONE = LOADOUTS + "/loadouts/{loadoutId}";
  private static final String NOSE = "hardpoint_nose";
  private static final Instant AT = Instant.parse("2026-12-20T18:00:00Z");

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(backendApiClient.get(
            LOADOUTS + "/ships/{shipId}", MemberShipLoadoutsDto.class, MEMBER, SHIP))
        .thenReturn(
            new MemberShipLoadoutsDto(
                SHIP,
                "Ada",
                "Constellation Andromeda",
                LOADOUT,
                List.of(
                    new LoadoutDto(OTHER, "Rennen", null, 1L, AT),
                    new LoadoutDto(LOADOUT, "Eskorte", null, 1L, AT))));
    when(backendApiClient.get(ONE, InspectedLoadoutDto.class, MEMBER, LOADOUT))
        .thenReturn(inspected(false));
  }

  @Test
  void theWindow_opensWithTheActiveLoadout_andOffersAllOfThem() throws Exception {
    assertThat(window(get(WINDOW)))
        .containsPattern("<option value=\"" + OTHER + "\"\\s*>Rennen</option>")
        .containsPattern("<option value=\"" + LOADOUT + "\" selected[^>]*>Eskorte .aktiv.</option>")
        .contains("href=\"https://www.erkul.games/loadout/abc\"")
        .contains("data-url=\"" + HANGAR + "/loadouts/" + LOADOUT + "\"")
        .contains("Hergestellt")
        .doesNotContain("data-testid=\"loadout-slot-empty\"")
        .doesNotContain("data-testid=\"loadout-value-report-open\"")
        .doesNotContain("Notiz");
  }

  @Test
  void aSharedLoadout_offersToEndItsShare_andAnUnsharedOneDoesNot() throws Exception {
    assertThat(window(get(WINDOW)))
        .doesNotContain("data-testid=\"member-share-end\"")
        .doesNotContain("data-testid=\"loadout-window-shared\"");

    when(backendApiClient.get(ONE, InspectedLoadoutDto.class, MEMBER, LOADOUT))
        .thenReturn(inspected(true));
    assertThat(window(get(WINDOW)))
        .contains("data-testid=\"loadout-window-shared\"")
        .containsPattern(
            "data-trigger=\"loadout-member-share-end\"[^>]*data-loadout-id=\"" + LOADOUT + "\"");
  }

  @Test
  void aRow_opensToTheQualitiesAndValuesOfItsPart_andStandsOnce() throws Exception {
    assertThat(window(get(WINDOW)))
        .containsPattern("(?s)id=\"loadout-slot-" + NOSE + "\".*Qualität: Emitter.*>640<")
        .containsOnlyOnce("data-testid=\"loadout-row\" data-slot=\"" + NOSE + "\"")
        .containsOnlyOnce("data-testid=\"loadout-row\" data-slot=\"rack\"")
        .doesNotContain("data-testid=\"loadout-part-values\"");
  }

  @Test
  void onlySlotsThatDeviate_andThoseAboveThem_stayWithTheSwitchOn() throws Exception {
    String html = window(get(WINDOW));

    assertThat(factory(html, "rack")).isTrue();
    assertThat(factory(html, "turret")).isFalse();
    assertThat(factory(html, "turret/gun")).isFalse();
    assertThat(factory(html, NOSE)).isFalse();
    assertThat(html).doesNotContain("data-testid=\"loadout-no-deviation\"");
  }

  @Test
  void aLoadoutThatIsGone_leavesOnlyTheNotice() throws Exception {
    when(backendApiClient.get(ONE, InspectedLoadoutDto.class, MEMBER, LOADOUT))
        .thenThrow(new BackendServiceException("not found", null, 404));

    for (String gone : List.of(LOADOUT.toString(), UUID.randomUUID().toString())) {
      assertThat(window(get(WINDOW).param("loadout", gone)))
          .contains("data-loadout-gone")
          .doesNotContain("data-testid=\"loadout-row\"");
    }
  }

  @Test
  void deleting_isRelayed_andAnswersWithoutContent() throws Exception {
    mockMvc
        .perform(
            delete(HANGAR + "/loadouts/" + LOADOUT)
                .header("X-Requested-With", "XMLHttpRequest")
                .with(admin())
                .with(csrf()))
        .andExpect(status().isNoContent());
    verify(backendApiClient).delete(ONE, Void.class, MEMBER, LOADOUT);
  }

  @Test
  void theMemberHangar_showsNumberAndActiveLoadout_andTheBan() throws Exception {
    ship();
    marks(new MemberLoadoutMarksDto(true, List.of(mark(2, "Eskorte"))));
    assertThat(render(get(HANGAR).param("fragment", "results")))
        .contains("data-url=\"" + WINDOW + "\"")
        .contains("2 Loadouts")
        .contains("aktiv: Eskorte")
        .contains("data-testid=\"loadout-sharing-lift\"")
        .doesNotContain("data-testid=\"loadout-sharing-ban\"");

    marks(new MemberLoadoutMarksDto(false, List.of()));
    assertThat(render(get(HANGAR).param("fragment", "results")))
        .contains("data-testid=\"loadout-sharing-ban\"")
        .doesNotContain("data-testid=\"member-loadouts-open\"");
  }

  @Test
  void unreadableMarks_leaveTheMemberHangarStanding() throws Exception {
    ship();
    when(backendApiClient.get(
            LOADOUTS + "?ships={ships}", MemberLoadoutMarksDto.class, MEMBER, SHIP.toString()))
        .thenThrow(new BackendServiceException("down", null, 503));

    assertThat(render(get(HANGAR)))
        .contains("data-testid=\"member-hangar-row\"")
        .contains("id=\"loadout-window\"")
        .doesNotContain("data-testid=\"member-sharing\"");
  }

  @Test
  void onlyAnAdministrator_isAdmitted() throws Exception {
    mockMvc
        .perform(
            get(WINDOW)
                .header("X-Requested-With", "XMLHttpRequest")
                .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
        .andExpect(status().isForbidden());
  }

  private void ship() {
    when(backendApiClient.get(
            startsWith("/api/v1/hangar/users/{userId}"),
            ArgumentMatchers.<ParameterizedTypeReference<PageResponse<ShipDto>>>any(),
            eq(MEMBER)))
        .thenReturn(
            new PageResponse<>(
                List.of(
                    new ShipDto(
                        SHIP,
                        "Ada",
                        null,
                        "LTI",
                        null,
                        false,
                        null,
                        null,
                        1L,
                        0L,
                        null,
                        new ShipOriginDto("PLEDGE", false),
                        false,
                        false,
                        null,
                        false)),
                0,
                50,
                1L,
                1,
                List.of()));
  }

  private void marks(MemberLoadoutMarksDto marks) {
    when(backendApiClient.get(
            LOADOUTS + "?ships={ships}", MemberLoadoutMarksDto.class, MEMBER, SHIP.toString()))
        .thenReturn(marks);
  }

  private static ShipLoadoutMark mark(long loadouts, String active) {
    return new ShipLoadoutMark(SHIP, loadouts, LOADOUT, active, false);
  }

  /** Tells whether the list item of a slot leaves the table while only deviations are listed. */
  private static boolean factory(String html, String path) {
    int row = html.indexOf("data-slot=\"" + path + "\"");
    assertThat(row).as(path).isPositive();
    int item = html.lastIndexOf("<li", row);
    return html.substring(item, html.indexOf('>', item)).contains("lo-factory");
  }

  private static InspectedLoadoutDto inspected(boolean shared) {
    PartQualityDto quality = quality(0, 640);
    UUID blueprint = UUID.fromString("10ad0000-0000-4000-8000-000000000007");
    ResolvedEntryDto crafted =
        new ResolvedEntryDto(
            GUN,
            false,
            false,
            LoadoutFitVerdict.FITS,
            List.of(),
            Acquisition.CRAFTED,
            blueprint,
            false,
            List.of(new ResolvedQualityDto(quality.position(), quality.quality(), false)),
            null);
    List<ResolvedSlotDto> slots =
        List.of(
            slot(
                NOSE,
                null,
                named(LoadoutSlotKind.WEAPON_GUN, null, SlotPosition.NOSE),
                GUN,
                PartOrigin.ENTRY,
                crafted),
            slot("rack", null, LoadoutSlotKind.MISSILE_LAUNCHER, RACK),
            slot("turret", null, LoadoutSlotKind.WEAPON_GUN, PDC),
            slot(
                "turret/gun",
                "turret",
                named(LoadoutSlotKind.WEAPON_GUN, null),
                null,
                PartOrigin.ENTRY,
                null));
    return new InspectedLoadoutDto(
        LOADOUT,
        "Eskorte",
        "https://www.erkul.games/loadout/abc",
        TYPE,
        "Constellation Andromeda",
        "4.8.0-live.1",
        false,
        shared,
        null,
        slots,
        0,
        List.of(new SlotQualityDto(NOSE, "Emitter", 1, false, quality.quality())),
        new SharedCalculationDto("4.8.0-live.1", 2, Set.of(), values(NOSE), noValues()));
  }

  private String window(MockHttpServletRequestBuilder request) throws Exception {
    return render(request.header("X-Requested-With", "XMLHttpRequest"));
  }

  private String render(MockHttpServletRequestBuilder request) throws Exception {
    String html =
        mockMvc
            .perform(request.with(admin()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).doesNotContain("??");
    return html;
  }

  private static RequestPostProcessor admin() {
    return oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }
}
