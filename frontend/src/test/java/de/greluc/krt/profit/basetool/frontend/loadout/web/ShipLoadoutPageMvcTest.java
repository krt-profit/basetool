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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.entry;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.named;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.noValues;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.ship;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.slot;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.withUnstatedHold;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBasis;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutComparisonRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMissionDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNotesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShareDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSharingDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartOrigin;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutsDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The loadout page of one ship and its relay (REQ-LOADOUT-027, REQ-LOADOUT-028). */
@SpringBootTest
class ShipLoadoutPageMvcTest {

  private static final UUID MEMBER = UUID.fromString("5e5e5e5e-0000-4000-8000-000000000011");
  private static final String PAGE = "/hangar/ships/" + SHIP + "/loadouts";
  private static final String CODE = "R1KQ2M9X0D";
  private static final String OF_SHIP = "/api/v1/loadouts/ships/{shipId}";
  private static final String OF_LOADOUT = "/api/v1/loadouts/{loadoutId}";
  private static final LoadoutDto STORED =
      new LoadoutDto(LOADOUT, "Eskorte", null, 3L, Instant.parse("2026-12-14T17:30:00Z"));

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    shipIs(ship(null, true));
    when(backendApiClient.post(
            eq(OF_SHIP + "/preview"), any(), eq(LoadoutPreviewDto.class), eq(SHIP)))
        .thenReturn(
            new LoadoutPreviewDto(
                SHIP,
                SHIP,
                false,
                null,
                List.of(
                    slot(
                        "hardpoint_nose",
                        null,
                        named(LoadoutSlotKind.WEAPON_GUN, null, SlotPosition.NOSE),
                        GUN),
                    slot(
                        "hardpoint_wing_left",
                        null,
                        named(LoadoutSlotKind.WEAPON_GUN, null),
                        GUN,
                        PartOrigin.STAND_IN,
                        entry(MISSILE, true)),
                    slot("missile_1", null, named(LoadoutSlotKind.MISSILE, 1), MISSILE),
                    slot("missile_2", null, named(LoadoutSlotKind.MISSILE, 2), MISSILE),
                    slot("missile_3", null, named(LoadoutSlotKind.MISSILE, 3), MISSILE)),
                List.of(new SlotPartDto("hardpoint_gone", GUN)),
                List.of()));
    when(backendApiClient.post(
            eq(OF_SHIP + "/calculation"), any(), eq(LoadoutCalculationDto.class), eq(SHIP)))
        .thenReturn(
            new LoadoutCalculationDto(
                SHIP,
                SHIP,
                null,
                1,
                false,
                List.of(),
                List.of(),
                Set.of(),
                values("hardpoint_nose")));
    when(backendApiClient.get(OF_LOADOUT + "/equipment", LoadoutEquipmentDto.class, LOADOUT))
        .thenReturn(
            new LoadoutEquipmentDto(
                LOADOUT,
                SHIP,
                5L,
                "4.8.0-live.1",
                null,
                List.of(new SlotEntryDto("hardpoint_nose", GUN.itemId(), null, null, List.of())),
                List.of()));
  }

  @Test
  void withoutALoadout_thePageShowsTheDefaultLoadoutReadOnly() throws Exception {
    String html = render(get(PAGE));

    assertThat(html)
        .contains("<h1>Ada · Loadouts</h1>")
        .contains("data-live-sync-topic=\"loadouts:" + MEMBER + "\"")
        .containsPattern("data-testid=\"loadout-tab-default\"[^>]*aria-current=\"page\"")
        .contains("data-testid=\"loadout-create\"")
        .contains("Was dieser Schiffstyp ab Werk trägt.")
        .doesNotContain("data-testid=\"loadout-activate\"")
        .doesNotContain("data-testid=\"loadout-delete-open\"");
    verify(backendApiClient)
        .post(
            OF_SHIP + "/preview",
            new LoadoutPreviewRequest(List.of(), null, List.of()),
            LoadoutPreviewDto.class,
            SHIP);
  }

  @Test
  void theTable_namesSlotsPartsMarksAndRuns() throws Exception {
    assertThat(render(get(PAGE)))
        .contains("Waffenplatz Nase")
        .contains("Attrition-3 Repeater")
        .contains("Veraltet · Werksteil zählt")
        .contains("Rakete 1–3")
        .contains("3 × ")
        .contains("hardpoint_gone");
  }

  @Test
  void anAssumptionAndAGap_areReadableInThePageItself() throws Exception {
    assertThat(render(get(PAGE)))
        .contains("data-testid=\"loadout-estimated\"")
        .contains(
            "warten nach jedem Schuss die Pause aus den Spieldaten ab, auch nach dem letzten.")
        .contains("etwa Displays oder Scheiben, verbrauchen nichts.")
        .contains("Ohne Wert: MSD-322 Rack")
        .doesNotContain("data-testid=\"loadout-hold-unstated\"");
  }

  @Test
  void aCargoHoldOfUnstatedUse_saysWhyItHasNoNumber() throws Exception {
    when(backendApiClient.post(
            eq(OF_SHIP + "/calculation"), any(), eq(LoadoutCalculationDto.class), eq(SHIP)))
        .thenReturn(
            new LoadoutCalculationDto(
                SHIP,
                SHIP,
                null,
                1,
                false,
                List.of(),
                List.of(),
                Set.of(),
                withUnstatedHold(values("hardpoint_nose"))));

    assertThat(render(get(PAGE)))
        .contains("Ohne Wert: Unbekanntes Teil")
        .containsOnlyOnce("data-testid=\"loadout-hold-unstated\"")
        .contains("Die Spieldaten sagen nicht, wie viel normale Fracht hier hineinpasst.");
  }

  @Test
  void aChosenLoadout_isComparedWithTheDefaultOneFromTheStart() throws Exception {
    LoadoutComparisonRequest preset =
        new LoadoutComparisonRequest(
            LoadoutBasis.DEFAULT,
            null,
            List.of(new SlotEntryRequest("hardpoint_nose", GUN.itemId(), null, null, List.of())),
            List.of());
    when(backendApiClient.post(OF_SHIP + "/comparison", preset, LoadoutValuesDto.class, SHIP))
        .thenReturn(noValues());

    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .containsPattern("<option value=\"DEFAULT\"\\s+selected=\"selected\">Standard-Loadout")
        .doesNotContain("data-testid=\"loadout-basis-unavailable\"");
    verify(backendApiClient).post(OF_SHIP + "/comparison", preset, LoadoutValuesDto.class, SHIP);
  }

  @Test
  void aChosenLoadout_isResolvedWithWhatItSets() throws Exception {
    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .containsPattern("data-testid=\"loadout-tab\"[^>]*aria-current=\"page\"")
        .contains("Gespeichert mit Build 4.8.0-live.1.")
        .contains("data-active-version=\"4\"")
        .contains("data-label-version=\"2\"")
        .contains("href=\"https://www.erkul.games/loadout/abc\"");
    verify(backendApiClient)
        .post(
            OF_SHIP + "/preview",
            new LoadoutPreviewRequest(
                List.of(
                    new SlotEntryRequest("hardpoint_nose", GUN.itemId(), null, null, List.of())),
                null,
                List.of()),
            LoadoutPreviewDto.class,
            SHIP);
  }

  @Test
  void theActiveLoadout_saysWhoSeesIt_andIsNotMarkedAgain() throws Exception {
    shipIs(ship(LOADOUT, true));

    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains("die Führung der Einheit des Schiffs")
        .contains("data-active=\"true\"")
        .doesNotContain("data-testid=\"loadout-activate\"");
  }

  @Test
  void anInactiveLoadout_saysWhoSeesItNow() throws Exception {
    LoadoutSharingDto unshared = new LoadoutSharingDto(false, List.of());
    LoadoutSharingDto shared =
        new LoadoutSharingDto(false, List.of(new LoadoutShareDto(LOADOUT, CODE)));
    LoadoutMissionDto chosen = new LoadoutMissionDto(LOADOUT, "Aurora");
    String untilShared = "bis du es teilst";
    String byCode = "Auch jedes Mitglied mit dem Code sieht es.";
    String inMission = "sehen es auch dessen Leitung und Teilnehmer.";

    shipIs(opened(unshared));
    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains(untilShared)
        .doesNotContain(byCode, inMission);

    shipIs(opened(shared));
    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains("Außer dir sehen Admins dieses Loadout.", byCode)
        .doesNotContain(untilShared, inMission);

    shipIs(opened(unshared, chosen));
    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains(inMission)
        .doesNotContain(untilShared, byCode);

    shipIs(opened(shared, chosen));
    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains(byCode, inMission)
        .doesNotContain(untilShared);
  }

  @Test
  void theDeleteButton_carriesTheMissionsWithThatChoice() throws Exception {
    shipIs(
        opened(
            new LoadoutSharingDto(false, List.of()),
            new LoadoutMissionDto(LOADOUT, "Aurora"),
            new LoadoutMissionDto(LOADOUT, "Borealis"),
            new LoadoutMissionDto(SHIP, "Foreign")));

    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains("data-missions=\"Aurora, Borealis\"")
        .contains("data-testid=\"loadout-delete-missions\"");
  }

  @Test
  void aDormantLoadout_canOnlyBeReadAndDeleted() throws Exception {
    shipIs(ship(null, false));
    when(backendApiClient.post(
            eq(OF_SHIP + "/preview"), any(), eq(LoadoutPreviewDto.class), eq(SHIP)))
        .thenReturn(
            new LoadoutPreviewDto(
                SHIP,
                SHIP,
                true,
                null,
                List.of(),
                List.of(new SlotPartDto("nose", GUN)),
                List.of()));
    when(backendApiClient.get("/api/v1/loadouts/{loadoutId}/notes", LoadoutNotesDto.class, LOADOUT))
        .thenReturn(
            new LoadoutNotesDto(
                LOADOUT,
                List.of(new LoadoutNoteDto(UUID.randomUUID(), "nose", "Vorher", 1, true))));

    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains("Die Einträge bleiben gespeichert und zählen nicht mit.")
        .contains("Deine Notizen bleiben gespeichert.")
        .doesNotContain("Das Spiel kennt diese Slots nicht mehr.")
        .contains("data-testid=\"loadout-dormant\"")
        .contains("data-testid=\"loadout-delete-open\"")
        .contains("Attrition-3 Repeater")
        .doesNotContain("data-testid=\"loadout-label-open\"")
        .doesNotContain("data-testid=\"loadout-copy-open\"")
        .doesNotContain("data-testid=\"loadout-activate\"")
        .doesNotContain("data-testid=\"loadout-values\"");
    verify(backendApiClient, never())
        .post(eq(OF_SHIP + "/calculation"), any(), eq(LoadoutCalculationDto.class), eq(SHIP));
  }

  @Test
  void theNameDialog_saysThatACopyTakesTheNotesAlong_andBoundsTheLink() throws Exception {
    assertThat(render(get(PAGE)))
        .contains("Teile, Herkunft, Qualität und deine privaten Notizen werden kopiert.")
        .containsPattern("name=\"erkulUrl\" maxlength=\"500\"");
  }

  @Test
  void aRunsSummary_holdsNoBlockElement() throws Exception {
    assertThat(render(get(PAGE)))
        .containsPattern("(?s)<summary><span[^>]*lo-row(?:(?!</summary>|<div).)*</summary>");
  }

  @Test
  void aLoadoutThatIsGone_showsTheDefaultOneAndSaysSo() throws Exception {
    assertThat(render(get(PAGE).param("loadout", UUID.randomUUID().toString())))
        .contains("data-testid=\"loadout-gone\"")
        .containsPattern("data-testid=\"loadout-tab-default\"[^>]*aria-current=\"page\"");
  }

  @Test
  void theEditorFragment_rendersWithoutThePage() throws Exception {
    assertThat(render(get(PAGE).param("fragment", "editor")))
        .contains("data-testid=\"loadout-tabs\"")
        .contains("Constellation Andromeda")
        .contains("data-page-heading=\"Ada · Loadouts\"")
        .doesNotContain("<h1>")
        .doesNotContain("loadout-label-modal\"");
  }

  @Test
  void valuesThatCannotBeRead_leaveTheTableStanding() throws Exception {
    when(backendApiClient.post(
            eq(OF_SHIP + "/calculation"), any(), eq(LoadoutCalculationDto.class), eq(SHIP)))
        .thenThrow(new BackendServiceException("backend down", null, 503));

    assertThat(render(get(PAGE)))
        .contains("data-testid=\"loadout-values-error\"")
        .contains("Waffenplatz Nase");
  }

  @Test
  void anotherMembersShip_isNotFound() throws Exception {
    when(backendApiClient.get(OF_SHIP, ShipLoadoutsDto.class, SHIP))
        .thenThrow(new BackendServiceException("not found", null, 404));

    mockMvc.perform(get(PAGE).with(member())).andExpect(status().isNotFound());
  }

  @Test
  void everyWrite_isRelayedToItsEndpoint() throws Exception {
    when(backendApiClient.post(
            OF_SHIP, new LoadoutCreateRequest("Eskorte", null), LoadoutDto.class, SHIP))
        .thenReturn(STORED);
    when(backendApiClient.post(
            OF_LOADOUT + "/copies", new LoadoutCopyRequest("Kopie"), LoadoutDto.class, LOADOUT))
        .thenReturn(STORED);
    when(backendApiClient.put(
            OF_LOADOUT + "/label",
            new LoadoutLabelRequest("Eskorte", null, 2L),
            LoadoutDto.class,
            LOADOUT))
        .thenReturn(STORED);
    when(backendApiClient.put(
            OF_SHIP + "/active",
            new ActiveLoadoutRequest(LOADOUT, 4L),
            ActiveLoadoutDto.class,
            SHIP))
        .thenReturn(new ActiveLoadoutDto(LOADOUT, null, 5L));

    send(post(PAGE), "{\"name\":\"Eskorte\",\"erkulUrl\":null}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(LOADOUT.toString()));
    send(post(PAGE + "/" + LOADOUT + "/copies"), "{\"name\":\"Kopie\"}")
        .andExpect(status().isCreated());
    send(put(PAGE + "/" + LOADOUT + "/label"), "{\"name\":\"Eskorte\",\"labelVersion\":2}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.labelVersion").value(3));
    send(put(PAGE + "/active"), "{\"loadoutId\":\"" + LOADOUT + "\",\"activeVersion\":4}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.activeVersion").value(5));
    send(delete(PAGE + "/" + LOADOUT), "").andExpect(status().isNoContent());
    verify(backendApiClient).delete(OF_LOADOUT, Void.class, LOADOUT);
  }

  @Test
  void aStaleWrite_comesBackAsTheBackendsConflict() throws Exception {
    when(backendApiClient.put(eq(OF_LOADOUT + "/label"), any(), eq(LoadoutDto.class), eq(LOADOUT)))
        .thenThrow(
            new BackendServiceException(
                "refused", null, 409, "OPTIMISTIC_LOCK", null, List.of(), "Geändert."));

    send(put(PAGE + "/" + LOADOUT + "/label"), "{\"name\":\"Eskorte\",\"labelVersion\":1}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }

  @Test
  void aSharedLoadout_showsItsCodeAndLink_insteadOfTheMenuEntry() throws Exception {
    shipIs(opened(new LoadoutSharingDto(false, List.of(new LoadoutShareDto(LOADOUT, CODE)))));

    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains("data-testid=\"loadout-share-code\"")
        .contains(">R1KQ-2M9X-0D<")
        .contains("href=\"/loadouts/code/" + CODE + "\"")
        .contains("data-testid=\"loadout-share-end\"")
        .doesNotContain("data-testid=\"loadout-share-open\"");
  }

  @Test
  void anUnsharedLoadout_canBeShared_unlessTheMemberIsBanned() throws Exception {
    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains("data-testid=\"loadout-share-open\"")
        .doesNotContain("data-testid=\"loadout-share-banned\"");

    shipIs(opened(new LoadoutSharingDto(true, List.of())));

    assertThat(render(get(PAGE).param("loadout", LOADOUT.toString())))
        .contains("data-testid=\"loadout-share-banned\"")
        .containsPattern("(?s)<button[^>]*data-testid=\"loadout-share-open\"[^>]*disabled");
  }

  @Test
  void sharingAndEndingIt_areRelayed() throws Exception {
    when(backendApiClient.put(OF_LOADOUT + "/share", null, LoadoutShareDto.class, LOADOUT))
        .thenReturn(new LoadoutShareDto(LOADOUT, CODE));

    send(put(PAGE + "/" + LOADOUT + "/share"), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value(CODE));
    send(delete(PAGE + "/" + LOADOUT + "/share"), "").andExpect(status().isNoContent());
    verify(backendApiClient).delete(OF_LOADOUT + "/share", Void.class, LOADOUT);
  }

  private static ShipLoadoutsDto opened(LoadoutSharingDto sharing, LoadoutMissionDto... missions) {
    ShipLoadoutsDto plain = ship(null, true);
    return new ShipLoadoutsDto(
        plain.shipId(),
        plain.shipName(),
        plain.shipTypeName(),
        true,
        plain.active(),
        plain.loadouts(),
        plain.needAttention(),
        sharing,
        List.of(missions));
  }

  private void shipIs(ShipLoadoutsDto ship) {
    when(backendApiClient.get(OF_SHIP, ShipLoadoutsDto.class, SHIP)).thenReturn(ship);
  }

  private String render(MockHttpServletRequestBuilder request) throws Exception {
    String html =
        mockMvc
            .perform(request.with(member()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).doesNotContain("??loadout");
    return html;
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
    return mockMvc.perform(
        request
            .header("X-Requested-With", "XMLHttpRequest")
            .with(member())
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static RequestPostProcessor member() {
    return oidcLogin().idToken(token -> token.subject(MEMBER.toString()));
  }
}
