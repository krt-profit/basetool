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
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.quality;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.Acquisition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDraft;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEdit;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponAssignment;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** The draft of the loadout editor and its changes (REQ-LOADOUT-006, REQ-LOADOUT-032). */
class LoadoutDraftsTest {

  private static final UUID PAINT = UUID.fromString("10ad0000-0000-4000-8000-0000000000aa");
  private static final UUID RECIPE = UUID.fromString("10ad0000-0000-4000-8000-0000000000bb");

  private final LoadoutBackendClient loadouts = mock(LoadoutBackendClient.class);
  private final LoadoutDrafts drafts = new LoadoutDrafts(loadouts);

  @Test
  void aNewPart_takesTheSlotsOfTheSwapPlan_andNamesWhatIsGone() {
    LoadoutDraft draft = LoadoutDrafts.of(equipment(1, null, entry("top/gun", GUN)));
    SlotPartDto gone = new SlotPartDto("top/gun", GUN);
    when(loadouts.planSwap(
            LOADOUT,
            new LoadoutSwapRequest(
                draft.current().entries(),
                new SlotEntryRequest("top", RACK.itemId(), Acquisition.UNKNOWN, null, List.of()))))
        .thenReturn(new LoadoutSwapDto(List.of(entry("top", RACK)), List.of(gone)));

    LoadoutDrafts.Edited edited =
        drafts.edit(LOADOUT, draft, new LoadoutEdit.Mount(List.of("top"), RACK.itemId()));

    assertThat(edited.dropped()).containsExactly(gone);
    assertThat(slots(edited.draft())).containsExactly("top");
    assertThat(edited.draft().saved()).isEqualTo(draft.saved());
    assertThat(changes(edited.draft())).isEqualTo(2);
  }

  @Test
  void resettingASlot_dropsItsEntryAndThoseBelow_butNoNeighbourOfSimilarName() {
    LoadoutDraft draft =
        LoadoutDrafts.of(
            equipment(1, null, entry("Top", RACK), entry("top/gun", GUN), entry("top_2", GUN)));

    LoadoutDrafts.Edited edited =
        drafts.edit(LOADOUT, draft, new LoadoutEdit.Reset(List.of("top")));

    assertThat(slots(edited.draft())).containsExactly("top_2");
  }

  @Test
  void anAssignment_replacesTheFormerOne_andThePresetRemovesIt() {
    LoadoutDraft draft = LoadoutDrafts.of(equipment(1, null));

    LoadoutDraft pilot =
        drafts
            .edit(LOADOUT, draft, new LoadoutEdit.Assign(List.of("nose"), WeaponAssignment.PILOT))
            .draft();
    LoadoutDraft own =
        drafts
            .edit(
                LOADOUT, pilot, new LoadoutEdit.Assign(List.of("NOSE"), WeaponAssignment.OWN_GROUP))
            .draft();
    LoadoutDraft preset =
        drafts.edit(LOADOUT, own, new LoadoutEdit.Assign(List.of("nose"), null)).draft();

    assertThat(own.current().assignments())
        .containsExactly(new SlotAssignmentDto("NOSE", WeaponAssignment.OWN_GROUP));
    assertThat(changes(own)).isEqualTo(1);
    assertThat(changes(preset)).isZero();
  }

  @Test
  void slotPaintAndAssignment_countOneEach_andTakingThemBackCountsNothing() {
    LoadoutDraft draft = LoadoutDrafts.of(equipment(1, null, entry("nose", GUN)));

    LoadoutDraft painted = drafts.edit(LOADOUT, draft, new LoadoutEdit.Paint(PAINT)).draft();
    LoadoutDraft assigned =
        drafts
            .edit(LOADOUT, painted, new LoadoutEdit.Assign(List.of("nose"), WeaponAssignment.PILOT))
            .draft();
    LoadoutDraft all =
        drafts.edit(LOADOUT, assigned, new LoadoutEdit.Reset(List.of("nose"))).draft();

    assertThat(changes(all)).isEqualTo(3);
    assertThat(changes(all.with(draft.saved()))).isZero();
  }

  @Test
  void onANewerState_ownChangesStay_theOtherTabsChangeStays_andTheOwnOneWinsOnTheSameSlot() {
    LoadoutDraft draft =
        LoadoutDrafts.of(
            equipment(1, null, entry("nose", GUN), entry("wing", GUN), entry("tail", GUN)));
    LoadoutDraft mine =
        draft.with(
            LoadoutDrafts.of(equipment(1, PAINT, entry("nose", MISSILE), entry("tail", GUN)))
                .saved());

    LoadoutDraft rebased =
        LoadoutDrafts.rebase(
            mine,
            equipment(
                2,
                null,
                entry("NOSE", RACK),
                entry("wing", RACK),
                entry("tail", GUN),
                entry("cooler", RACK)));

    assertThat(rebased.equipmentVersion()).isEqualTo(2);
    assertThat(rebased.current().paintItemId()).isEqualTo(PAINT);
    assertThat(rebased.current().entries())
        .extracting(SlotEntryRequest::slot, SlotEntryRequest::itemId)
        .containsExactlyInAnyOrder(
            tuple("nose", MISSILE.itemId()),
            tuple("tail", GUN.itemId()),
            tuple("cooler", RACK.itemId()));
    assertThat(changes(rebased)).isEqualTo(3);
  }

  @Test
  void aPartForARun_isMountedOnEachOfItsSlots_withoutAPlan() {
    LoadoutDraft draft = LoadoutDrafts.of(equipment(1, null, entry("m1", GUN), entry("nose", GUN)));

    LoadoutDraft mounted =
        drafts
            .edit(
                LOADOUT, draft, new LoadoutEdit.Mount(List.of("M1", "m2", "m3"), MISSILE.itemId()))
            .draft();

    assertThat(mounted.current().entries())
        .extracting(SlotEntryRequest::slot, SlotEntryRequest::itemId)
        .containsExactlyInAnyOrder(
            tuple("nose", GUN.itemId()),
            tuple("M1", MISSILE.itemId()),
            tuple("m2", MISSILE.itemId()),
            tuple("m3", MISSILE.itemId()));
    verifyNoInteractions(loadouts);
  }

  @Test
  void anAcquisition_givesASlotWithoutAnEntryOneWithItsPart_andLeavesAnEmptiedSlotAlone() {
    LoadoutDraft draft =
        LoadoutDrafts.of(
            equipment(
                1,
                null,
                entry("wing", RACK),
                new SlotEntryDto("tail", null, null, null, List.of())));

    LoadoutDraft bought =
        drafts
            .edit(
                LOADOUT,
                draft,
                new LoadoutEdit.Acquire(
                    List.of("nose", "WING", "tail"), GUN.itemId(), Acquisition.PURCHASED))
            .draft();

    assertThat(bought.current().entries())
        .extracting(SlotEntryRequest::slot, SlotEntryRequest::itemId, SlotEntryRequest::acquisition)
        .containsExactlyInAnyOrder(
            tuple("nose", GUN.itemId(), Acquisition.PURCHASED),
            tuple("wing", RACK.itemId(), Acquisition.PURCHASED),
            tuple("tail", null, null));
    assertThat(changes(bought)).isEqualTo(2);
  }

  @Test
  void aQuality_isKeptPerPosition_and500IsTheSameAsNone_inWhateverOrder() {
    LoadoutDraft crafted =
        LoadoutDrafts.of(equipment(1, null, crafted(quality(0, 900), quality(1, 800))));

    LoadoutDraft lowered = stated(crafted, 0, 100);
    assertThat(qualities(lowered)).containsExactlyInAnyOrder(quality(0, 100), quality(1, 800));
    assertThat(changes(stated(lowered, 0, 900))).isZero();
    assertThat(qualities(stated(crafted, 0, 500))).containsExactly(quality(1, 800));
    assertThat(qualities(stated(crafted, 1, null))).containsExactly(quality(0, 900));
  }

  @Test
  void aQuality_namesTheBlueprintItBelongsTo_andDropsThoseOfAnotherOne() {
    LoadoutDraft unnamed =
        LoadoutDrafts.of(
            equipment(
                1,
                null,
                new SlotEntryDto("nose", GUN.itemId(), Acquisition.CRAFTED, null, List.of())));
    LoadoutDraft gone =
        LoadoutDrafts.of(
            equipment(
                1,
                null,
                new SlotEntryDto(
                    "nose",
                    GUN.itemId(),
                    Acquisition.CRAFTED,
                    UUID.randomUUID(),
                    List.of(quality(1, 700)))));

    assertThat(stated(unnamed, 0, 800).current().entries())
        .extracting(SlotEntryRequest::blueprintGuid, SlotEntryRequest::qualities)
        .containsExactly(tuple(RECIPE, List.of(quality(0, 800))));
    assertThat(stated(gone, 0, 800).current().entries())
        .extracting(SlotEntryRequest::blueprintGuid, SlotEntryRequest::qualities)
        .containsExactly(tuple(RECIPE, List.of(quality(0, 800))));
  }

  @Test
  void leavingCrafted_andAnotherBlueprint_dropWhatBelongedToTheFormer() {
    LoadoutDraft crafted = LoadoutDrafts.of(equipment(1, null, crafted(quality(0, 900))));
    UUID other = UUID.randomUUID();

    SlotEntryRequest looted =
        only(
            drafts.edit(
                LOADOUT,
                crafted,
                new LoadoutEdit.Acquire(List.of("nose"), GUN.itemId(), Acquisition.LOOTED)));
    SlotEntryRequest remade =
        only(
            drafts.edit(LOADOUT, crafted, new LoadoutEdit.ChooseBlueprint(List.of("nose"), other)));

    assertThat(looted.blueprintGuid()).isNull();
    assertThat(looted.qualities()).isEmpty();
    assertThat(remade.blueprintGuid()).isEqualTo(other);
    assertThat(remade.qualities()).isEmpty();
  }

  private LoadoutDraft stated(LoadoutDraft draft, int option, @Nullable Integer quality) {
    return drafts
        .edit(
            LOADOUT,
            draft,
            new LoadoutEdit.StateQuality(
                List.of("nose"), RECIPE, quality(option, 0).position(), quality))
        .draft();
  }

  private static List<PartQualityDto> qualities(LoadoutDraft draft) {
    return draft.current().entries().getFirst().qualities();
  }

  private static SlotEntryRequest only(LoadoutDrafts.Edited edited) {
    assertThat(edited.draft().current().entries()).hasSize(1);
    return edited.draft().current().entries().getFirst();
  }

  private static SlotEntryDto crafted(PartQualityDto... qualities) {
    return new SlotEntryDto(
        "nose", GUN.itemId(), Acquisition.CRAFTED, RECIPE, Arrays.asList(qualities));
  }

  private static LoadoutEquipmentDto equipment(
      long version, @Nullable UUID paint, SlotEntryDto... entries) {
    return new LoadoutEquipmentDto(
        LOADOUT, SHIP, version, "4.8.0-live.1", paint, Arrays.asList(entries), List.of());
  }

  private static SlotEntryDto entry(String slot, LoadoutPartDto part) {
    return new SlotEntryDto(slot, part.itemId(), Acquisition.UNKNOWN, null, List.of());
  }

  private static List<String> slots(LoadoutDraft draft) {
    return draft.current().entries().stream().map(SlotEntryRequest::slot).toList();
  }

  private static int changes(LoadoutDraft draft) {
    return EquipmentChanges.between(draft.saved(), draft.current()).count();
  }
}
