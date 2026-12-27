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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.RACK;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.SHIP;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.named;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.noValues;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.part;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.quality;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.slot;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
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
import de.greluc.krt.profit.basetool.frontend.loadout.model.Acquisition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ComparableLoadoutDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutBasis;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCandidateDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCandidatesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutComparisonRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMarksDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNotesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueReportRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValuesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartOrigin;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartRecipeDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RecipeQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutMark;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPosition;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The editor's edits that are not saved, its part dialog and its save (REQ-LOADOUT-032). */
@SpringBootTest
class LoadoutDraftMvcTest {

  private static final UUID MEMBER = UUID.fromString("5e5e5e5e-0000-4000-8000-000000000012");
  private static final String PAGE = "/hangar/ships/" + SHIP + "/loadouts/" + LOADOUT;
  private static final String OF_SHIP = "/api/v1/loadouts/ships/{shipId}";
  private static final String OF_LOADOUT = "/api/v1/loadouts/{loadoutId}";
  private static final UUID NOTE = UUID.fromString("5e5e5e5e-0000-4000-8000-000000000013");
  private static final LoadoutPartDto OTHER_GUN = part("Panther", "WeaponGun", "Gun", 3);
  private static final String STATE =
      """
      {"entries":[{"slot":"hardpoint_nose","itemId":"%s"}],"paintItemId":null,"assignments":[]}\
      """
          .formatted(GUN.itemId());
  private static final String DRAFT =
      "{\"equipmentVersion\":5,\"saved\":%s,\"current\":%s}".formatted(STATE, STATE);

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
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
                        OTHER_GUN)),
                List.of(),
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
  }

  @Test
  void aMountedPart_countsAsOneChange_andNamesWhatIsLeftOut() throws Exception {
    when(backendApiClient.post(
            eq(OF_LOADOUT + "/swap-plan"), any(), eq(LoadoutSwapDto.class), eq(LOADOUT)))
        .thenReturn(
            new LoadoutSwapDto(
                List.of(entry("hardpoint_nose", OTHER_GUN)),
                List.of(new SlotPartDto("hardpoint_nose/barrel", MISSILE))));

    assertThat(
            render(
                "/draft",
                "{\"draft\":%s,\"edit\":{\"kind\":\"MOUNT\",\"slots\":[\"hardpoint_nose\"],\"itemId\":\"%s\"}}"
                    .formatted(DRAFT, OTHER_GUN.itemId())))
        .contains("data-changes=\"1\"")
        .contains("data-loadout-id=\"" + LOADOUT + "\"")
        .contains("1 Änderung, noch nicht gespeichert")
        .contains("Passt nicht auf das neue Teil und entfällt: Ignite II")
        .contains("Panther")
        .contains("data-testid=\"loadout-part-open\"")
        .contains("data-testid=\"loadout-value\"")
        .contains("data-testid=\"loadout-assumptions\"")
        .contains("data-testid=\"loadout-part-details\"")
        .contains("data-testid=\"loadout-values-toggle\"")
        .doesNotContain("data-testid=\"loadout-tabs\"");
  }

  @Test
  void aCraftedPart_asksForAQualityPerPosition_andTellsWhetherTheBlueprintIsOwned()
      throws Exception {
    UUID blueprint = UUID.randomUUID();
    resolvesTo(
        List.of(slotWith("hardpoint_nose", crafted(blueprint, true))),
        recipe(blueprint, "Emitter", "Frame", "Frame"));

    assertThat(render("/draft", "{\"draft\":%s,\"edit\":null}".formatted(DRAFT)))
        .contains("Erhalten durch")
        .containsPattern("<option value=\"CRAFTED\"\\s+selected=\"selected\">Hergestellt")
        .contains("Du besitzt den Blueprint für dieses Teil.")
        .contains("Emitter</label>")
        .contains("Frame (2)</label>")
        .contains("Frame (3)</label>")
        .contains("data-blueprint=\"" + blueprint + "\"")
        .containsPattern("data-position=\"\\{&quot;tierIndex&quot;:0[^>]*value=\"900\"")
        .contains("Ohne Angabe zählt 500.")
        .doesNotContain("data-testid=\"loadout-blueprint\"");
  }

  @Test
  void everyDisclosure_hasAnIdOfItsOwn_thatKeepsItOpen() throws Exception {
    String html = render("/draft", "{\"draft\":%s,\"edit\":null}".formatted(DRAFT));

    List<String> disclosures =
        Pattern.compile("<details[^>]*>").matcher(html).results().map(MatchResult::group).toList();
    assertThat(disclosures)
        .hasSizeGreaterThan(1)
        .allMatch(tag -> tag.contains("data-preserve-open"))
        .allMatch(tag -> tag.contains(" id=\"loadout-"));
    assertThat(disclosures.stream().map(tag -> tag.replaceAll(".* id=\"([^\"]*)\".*", "$1")))
        .doesNotHaveDuplicates();
  }

  @Test
  void ofSeveralBlueprints_thePanelAsksForOne_beforeAnyQuality() throws Exception {
    resolvesTo(
        List.of(slotWith("hardpoint_nose", crafted(null, false))),
        recipe(UUID.randomUUID(), "Emitter"),
        recipe(UUID.randomUUID(), "Emitter"));

    assertThat(render("/draft", "{\"draft\":%s,\"edit\":null}".formatted(DRAFT)))
        .contains("data-testid=\"loadout-blueprint-missing\"")
        .contains("Panther (2)")
        .contains("Den Blueprint für dieses Teil besitzt du nicht.")
        .doesNotContain("data-testid=\"loadout-quality\"");
  }

  @Test
  void aRunOfEqualSlots_canBeChangedAsOne() throws Exception {
    resolvesTo(
        List.of(
            slotWith("missile_1", crafted(null, null)),
            slotWith("missile_2", crafted(null, null)),
            slotWith("missile_3", crafted(null, null))));

    assertThat(render("/draft", "{\"draft\":%s,\"edit\":null}".formatted(DRAFT)))
        .contains("Alle ändern")
        .contains("id=\"loadout-acquisition-run-missile_1\"")
        .contains("id=\"loadout-acquisition-slot-missile_1\"")
        .contains("Für dieses Teil gibt es keine Qualitätspositionen.");
  }

  @Test
  void aNote_standsInItsSlot_andOneWhoseSlotIsGoneInAListOfItsOwn() throws Exception {
    resolvesTo(
        List.of(
            slotWith("missile_1", crafted(null, null)),
            slotWith("missile_2", crafted(null, null)),
            slotWith("missile_3", crafted(null, null))));
    when(backendApiClient.get(OF_LOADOUT + "/notes", LoadoutNotesDto.class, LOADOUT))
        .thenReturn(
            new LoadoutNotesDto(
                LOADOUT,
                List.of(
                    new LoadoutNoteDto(NOTE, "missile_2", "Vorher <tauschen>", 7, false),
                    new LoadoutNoteDto(UUID.randomUUID(), "gone", "Alt", 1, true))));

    assertThat(render("/draft", "{\"draft\":%s,\"edit\":null}".formatted(DRAFT)))
        .contains("Vorher &lt;tauschen&gt;</textarea>")
        .contains("data-note-id=\"" + NOTE + "\"")
        .contains("data-note-version=\"7\"")
        .contains("id=\"loadout-note-save-missile_1\"")
        .contains("id=\"loadout-note-save-missile_2\"")
        .contains("data-testid=\"loadout-noted\"")
        .contains("Notizen ohne Slot")
        .contains("data-testid=\"loadout-note-move\"")
        .contains("data-testid=\"loadout-entry-move\"")
        .containsPattern("<option value=\"missile_2\"[^>]*data-noted=\"true\"")
        .doesNotContain("data-testid=\"loadout-run\"");
  }

  @Test
  void notesThatCannotBeRead_leaveTheSlotsStanding() throws Exception {
    assertThat(render("/draft", "{\"draft\":%s,\"edit\":null}".formatted(DRAFT)))
        .contains("data-testid=\"loadout-note-error\"")
        .contains("data-testid=\"loadout-part-open\"")
        .doesNotContain("data-testid=\"loadout-note\"");
  }

  @Test
  void aNotesWrites_reachTheBackendWithTheirCounter() throws Exception {
    String notes = PAGE + "/notes";

    send(post(notes), "{\"slot\":\"nose\",\"text\":\"Neu\"}").andExpect(status().isCreated());
    send(put(notes + "/" + NOTE), "{\"text\":\"Neu\",\"version\":7}").andExpect(status().isOk());
    send(put(notes + "/" + NOTE + "/slot"), "{\"slot\":\"a\",\"version\":7}")
        .andExpect(status().isOk());
    send(delete(notes + "/" + NOTE).param("version", "7"), "").andExpect(status().isNoContent());

    String ofNote = OF_LOADOUT + "/notes/{noteId}";
    verify(backendApiClient)
        .post(
            OF_LOADOUT + "/notes",
            new LoadoutNoteCreateRequest("nose", "Neu"),
            LoadoutNoteDto.class,
            LOADOUT);
    verify(backendApiClient)
        .put(ofNote, new LoadoutNoteRequest("Neu", 7L), LoadoutNoteDto.class, LOADOUT, NOTE);
    verify(backendApiClient)
        .put(
            ofNote + "/slot",
            new LoadoutNoteMoveRequest("a", 7L),
            LoadoutNoteDto.class,
            LOADOUT,
            NOTE);
    verify(backendApiClient).delete(ofNote + "?version={version}", Void.class, LOADOUT, NOTE, 7L);
  }

  @Test
  void aMove_answersWithTheNamesOfWhatStayed() throws Exception {
    LoadoutMoveRequest move = new LoadoutMoveRequest(5L, "a", "b", true);
    when(backendApiClient.post(OF_LOADOUT + "/moves", move, LoadoutMoveDto.class, LOADOUT))
        .thenReturn(
            new LoadoutMoveDto(
                new LoadoutEquipmentDto(LOADOUT, SHIP, 6L, null, null, List.of(), List.of()),
                List.of(new SlotPartDto("a/gun", OTHER_GUN), new SlotPartDto("a/empty", null)),
                null));

    send(
            post(PAGE + "/moves"),
            "{\"equipmentVersion\":5,\"from\":\"a\",\"to\":\"b\",\"replace\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stayed", contains("Panther")));
  }

  private void resolvesTo(List<ResolvedSlotDto> slots, PartRecipeDto... recipes) {
    when(backendApiClient.post(
            eq(OF_SHIP + "/preview"), any(), eq(LoadoutPreviewDto.class), eq(SHIP)))
        .thenReturn(
            new LoadoutPreviewDto(
                SHIP, SHIP, false, null, slots, List.of(), Arrays.asList(recipes)));
  }

  private static ResolvedSlotDto slotWith(String path, ResolvedEntryDto entry) {
    return slot(
        path, null, named(LoadoutSlotKind.WEAPON_GUN, null), OTHER_GUN, PartOrigin.ENTRY, entry);
  }

  private static ResolvedEntryDto crafted(@Nullable UUID blueprint, @Nullable Boolean owned) {
    return new ResolvedEntryDto(
        OTHER_GUN,
        false,
        false,
        LoadoutFitVerdict.FITS,
        List.of(),
        Acquisition.CRAFTED,
        blueprint,
        false,
        blueprint == null
            ? List.of()
            : List.of(new ResolvedQualityDto(quality(0, 900).position(), 900, false)),
        owned);
  }

  private static PartRecipeDto recipe(UUID blueprint, String... slotNames) {
    return new PartRecipeDto(
        OTHER_GUN.itemId(),
        blueprint,
        "Panther",
        IntStream.range(0, slotNames.length)
            .mapToObj(
                option -> new RecipeQualityDto(quality(option, 0).position(), slotNames[option]))
            .toList());
  }

  @Test
  void aComparison_offersTheMembersLoadouts_andKeepsTheChosenOne() throws Exception {
    UUID other = UUID.fromString("10ad0000-0000-4000-8000-000000000009");
    when(backendApiClient.get(
            eq(OF_SHIP + "/comparison"),
            ArgumentMatchers.<ParameterizedTypeReference<List<ComparableLoadoutDto>>>any(),
            eq(SHIP)))
        .thenReturn(
            List.of(
                new ComparableLoadoutDto(LOADOUT, "Eskorte", SHIP, "Ada"),
                new ComparableLoadoutDto(other, "Jagd", UUID.randomUUID(), "Bea")));
    LoadoutComparisonRequest compared =
        new LoadoutComparisonRequest(
            LoadoutBasis.LOADOUT,
            other,
            List.of(new SlotEntryRequest("hardpoint_nose", GUN.itemId(), null, null, null)),
            List.of());
    when(backendApiClient.post(OF_SHIP + "/comparison", compared, LoadoutValuesDto.class, SHIP))
        .thenReturn(noValues());

    assertThat(
            render(
                "/draft", "{\"draft\":%s,\"edit\":null,\"basis\":\"%s\"}".formatted(DRAFT, other)))
        .contains("Eskorte (gespeicherter Stand)")
        .containsPattern("<option value=\"" + other + "\"\\s+selected=\"selected\">Jagd \\(Bea\\)")
        .contains("data-testid=\"loadout-basis-assignment\"")
        .doesNotContain("data-testid=\"loadout-basis-unavailable\"");
    verify(backendApiClient).post(OF_SHIP + "/comparison", compared, LoadoutValuesDto.class, SHIP);
  }

  @Test
  void aBasisThatCannotBeRead_leavesTheValuesStanding() throws Exception {
    assertThat(
            render("/draft", "{\"draft\":%s,\"edit\":null,\"basis\":\"DEFAULT\"}".formatted(DRAFT)))
        .contains("data-testid=\"loadout-basis-unavailable\"")
        .contains("data-testid=\"loadout-value\"")
        .doesNotContain("data-testid=\"loadout-difference\"");
  }

  @Test
  void aBasisThatIsNone_isRefused() throws Exception {
    send(post(PAGE + "/draft"), "{\"draft\":%s,\"edit\":null,\"basis\":\"else\"}".formatted(DRAFT))
        .andExpect(status().isBadRequest());
  }

  @Test
  void theNumberOfLoadouts_isThatOfTheShip_besideThatOfTheHangar() throws Exception {
    String marks = "/api/v1/loadouts/marks?ships={ships}";
    when(backendApiClient.get(marks, LoadoutMarksDto.class, SHIP.toString()))
        .thenReturn(
            new LoadoutMarksDto(9, List.of(new ShipLoadoutMark(SHIP, 2, null, null, false))));
    when(backendApiClient.get(marks, LoadoutMarksDto.class, ""))
        .thenReturn(new LoadoutMarksDto(9, List.of()));

    send(get("/hangar/loadout-counts").param("shipId", SHIP.toString()), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ofShip").value(2))
        .andExpect(jsonPath("$.total").value(9));
    send(get("/hangar/loadout-counts"), "")
        .andExpect(jsonPath("$.ofShip").value(0))
        .andExpect(jsonPath("$.total").value(9));
  }

  @Test
  void aReportOfAWrongValue_isRelayedWithTheSlotsOnView() throws Exception {
    send(
            post(PAGE + "/value-reports"),
            "{\"value\":\"NOMINAL_DPS\",\"shown\":1100.5,\"text\":null," + STATE.substring(1))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .post(
            OF_LOADOUT + "/value-reports",
            new LoadoutValueReportRequest(
                LoadoutValueKind.NOMINAL_DPS,
                1100.5,
                null,
                List.of(new SlotEntryRequest("hardpoint_nose", GUN.itemId(), null, null, null)),
                List.of()),
            Void.class,
            LOADOUT);
  }

  @Test
  void aDraftWithoutAChange_hidesTheSaveBar() throws Exception {
    assertThat(render("/draft", "{\"draft\":%s,\"edit\":null}".formatted(DRAFT)))
        .containsPattern("<form id=\"loadout-draft\"[^>]*data-changes=\"0\"[^>]*hidden");
  }

  @Test
  void anEditWithoutItsSlot_isRefused() throws Exception {
    send(post(PAGE + "/draft"), "{\"draft\":%s,\"edit\":{\"kind\":\"EMPTY\"}}".formatted(DRAFT))
        .andExpect(status().isBadRequest());
  }

  @Test
  void theNoticeOfAConflict_namesTheSlotAnotherPageChanged_andOffersBothWays() throws Exception {
    savedElsewhere();

    assertThat(render("/draft/conflict", DRAFT))
        .contains("role=\"alert\"")
        .contains("Waffenplatz Nase")
        .contains("Panther")
        .contains("data-testid=\"loadout-draft-rebase\"")
        .contains("data-testid=\"loadout-conflict-drop\"");
  }

  @Test
  void aRebasedDraft_carriesTheNewCounter_andOnlyItsOwnChanges() throws Exception {
    savedElsewhere();

    assertThat(render("/draft/rebase", "{\"draft\":%s,\"edit\":null}".formatted(DRAFT)))
        .contains("&quot;equipmentVersion&quot;:6")
        .contains("data-changes=\"0\"");
  }

  @Test
  void thePartDialog_listsTheFittingParts_withTheirMarks() throws Exception {
    when(backendApiClient.post(
            eq(OF_SHIP + "/candidates"), any(), eq(LoadoutCandidatesDto.class), eq(SHIP)))
        .thenReturn(
            new LoadoutCandidatesDto(
                "hardpoint_nose",
                List.of(
                    new LoadoutCandidateDto(
                        GUN, true, LoadoutFitVerdict.FITS, true, values("hardpoint_nose")),
                    new LoadoutCandidateDto(
                        RACK, false, LoadoutFitVerdict.UNVERIFIED, null, noValues()))));

    assertThat(
            render(
                "/parts",
                "{\"slot\":\"hardpoint_nose\",\"entries\":[],\"mounted\":\"%s\"}"
                    .formatted(GUN.itemId())))
        .containsPattern("data-item-id=\"" + GUN.itemId() + "\"[^>]*aria-current=\"true\"")
        .contains("Eingebaut")
        .contains("Ab Werk")
        .contains("Blueprint vorhanden")
        .contains("Ungeprüft")
        .contains("data-amount=\"540.4\"")
        .contains("(geschätzt)");
  }

  @Test
  void aSlotNothingFits_saysSo() throws Exception {
    when(backendApiClient.post(
            eq(OF_SHIP + "/candidates"), any(), eq(LoadoutCandidatesDto.class), eq(SHIP)))
        .thenReturn(new LoadoutCandidatesDto("hardpoint_nose", List.of()));

    assertThat(render("/parts", "{\"slot\":\"hardpoint_nose\",\"entries\":[],\"mounted\":null}"))
        .contains("data-testid=\"loadout-parts-empty\"")
        .doesNotContain("<table");
  }

  @Test
  void aSave_isRelayed_andAStaleOneComesBackAsConflict() throws Exception {
    String body = "{\"equipmentVersion\":5," + STATE.substring(1);
    LoadoutEquipmentRequest saved =
        new LoadoutEquipmentRequest(
            5L,
            List.of(new SlotEntryRequest("hardpoint_nose", GUN.itemId(), null, null, null)),
            null,
            List.of());
    when(backendApiClient.put(OF_LOADOUT + "/equipment", saved, LoadoutEquipmentDto.class, LOADOUT))
        .thenReturn(equipment(6L, GUN))
        .thenThrow(
            new BackendServiceException(
                "refused", null, 409, "OPTIMISTIC_LOCK", null, List.of(), "Geändert."));

    send(put(PAGE + "/equipment"), body).andExpect(status().isOk());
    send(put(PAGE + "/equipment"), body).andExpect(status().isConflict());
    verify(backendApiClient, times(2))
        .put(OF_LOADOUT + "/equipment", saved, LoadoutEquipmentDto.class, LOADOUT);
  }

  private void savedElsewhere() {
    when(backendApiClient.get(OF_LOADOUT + "/equipment", LoadoutEquipmentDto.class, LOADOUT))
        .thenReturn(equipment(6L, OTHER_GUN));
  }

  private static LoadoutEquipmentDto equipment(long version, LoadoutPartDto gun) {
    return new LoadoutEquipmentDto(
        LOADOUT, SHIP, version, null, null, List.of(entry("hardpoint_nose", gun)), List.of());
  }

  private static SlotEntryDto entry(String slot, LoadoutPartDto part) {
    return new SlotEntryDto(slot, part.itemId(), null, null, List.of());
  }

  private String render(String path, String body) throws Exception {
    String html =
        send(post(PAGE + path), body)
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
            .with(oidcLogin().idToken(token -> token.subject(MEMBER.toString())))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
