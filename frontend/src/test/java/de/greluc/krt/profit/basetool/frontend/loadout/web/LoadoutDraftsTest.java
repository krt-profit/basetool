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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.Acquisition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDraft;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEdit;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEditKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSwapRequest;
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
import org.springframework.web.server.ResponseStatusException;

/** The draft of the loadout editor and its changes (REQ-LOADOUT-006, REQ-LOADOUT-032). */
class LoadoutDraftsTest {

  private static final UUID PAINT = UUID.fromString("10ad0000-0000-4000-8000-0000000000aa");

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
                new SlotEntryRequest("top", RACK.itemId(), null, null, null))))
        .thenReturn(new LoadoutSwapDto(List.of(entry("top", RACK)), List.of(gone)));

    LoadoutDrafts.Edited edited =
        drafts.edit(LOADOUT, draft, edit(LoadoutEditKind.MOUNT, "top", RACK.itemId(), null));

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
        drafts.edit(LOADOUT, draft, edit(LoadoutEditKind.RESET, "top", null, null));

    assertThat(slots(edited.draft())).containsExactly("top_2");
  }

  @Test
  void anAssignment_replacesTheFormerOne_andThePresetRemovesIt() {
    LoadoutDraft draft = LoadoutDrafts.of(equipment(1, null));

    LoadoutDraft pilot =
        drafts
            .edit(
                LOADOUT, draft, edit(LoadoutEditKind.ASSIGN, "nose", null, WeaponAssignment.PILOT))
            .draft();
    LoadoutDraft own =
        drafts
            .edit(
                LOADOUT,
                pilot,
                edit(LoadoutEditKind.ASSIGN, "NOSE", null, WeaponAssignment.OWN_GROUP))
            .draft();
    LoadoutDraft preset =
        drafts.edit(LOADOUT, own, edit(LoadoutEditKind.ASSIGN, "nose", null, null)).draft();

    assertThat(own.current().assignments())
        .containsExactly(new SlotAssignmentDto("NOSE", WeaponAssignment.OWN_GROUP));
    assertThat(changes(own)).isEqualTo(1);
    assertThat(changes(preset)).isZero();
  }

  @Test
  void slotPaintAndAssignment_countOneEach_andTakingThemBackCountsNothing() {
    LoadoutDraft draft = LoadoutDrafts.of(equipment(1, null, entry("nose", GUN)));

    LoadoutDraft painted =
        drafts.edit(LOADOUT, draft, edit(LoadoutEditKind.PAINT, null, PAINT, null)).draft();
    LoadoutDraft assigned =
        drafts
            .edit(
                LOADOUT,
                painted,
                edit(LoadoutEditKind.ASSIGN, "nose", null, WeaponAssignment.PILOT))
            .draft();
    LoadoutDraft all =
        drafts.edit(LOADOUT, assigned, edit(LoadoutEditKind.RESET, "nose", null, null)).draft();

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
  void anEditWithoutItsSlot_isRefused() {
    LoadoutDraft draft = LoadoutDrafts.of(equipment(1, null));

    assertThatThrownBy(
            () -> drafts.edit(LOADOUT, draft, edit(LoadoutEditKind.EMPTY, null, null, null)))
        .isInstanceOf(ResponseStatusException.class);
  }

  private static LoadoutEdit edit(
      LoadoutEditKind kind,
      @Nullable String slot,
      @Nullable UUID itemId,
      @Nullable WeaponAssignment assignment) {
    return new LoadoutEdit(kind, slot, itemId, assignment);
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
