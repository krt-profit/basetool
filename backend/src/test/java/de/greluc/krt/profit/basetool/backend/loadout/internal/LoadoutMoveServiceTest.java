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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE_GUN;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.stored;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/** Covers moving an entry, and a note alone, to another slot of the loadout (REQ-LOADOUT-018). */
@SpringBootTest
@Transactional
class LoadoutMoveServiceTest {

  private static final String BELLY = "belly";
  private static final String BELLY_GUN = "belly/gun";

  @Autowired private LoadoutMoveService service;
  @Autowired private LoadoutNoteService notes;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutService loadouts;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;

  private EquipmentFixtures parts;
  private User member;
  private LoadoutDto loadout;
  private UUID twin;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Moved" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    parts.shipPort(null, BELLY, "Turret", 3, null);
    twin = parts.turretWith("Twin", 2, "left", "gun");
    member = hangar.user("member");
    loadout =
        loadouts.create(
            member.getId(),
            hangar.ship(member, parts.type).getId(),
            new LoadoutCreateRequest("Escort", null));
  }

  @Test
  void movingATurret_movesItsGunsAndNotes_withTheirOrigin() {
    save(
        0,
        entry(NOSE, twin),
        new SlotEntryRequest(NOSE_GUN, parts.otherGun, Acquisition.LOOTED, null, null),
        entry(SHIELD, parts.otherShield));
    note(NOSE, "turret");
    note(NOSE_GUN, "gun");
    note(SHIELD, "shield");

    LoadoutMoveDto moved = move(1, NOSE, "Belly", false);

    assertThat(moved.equipment().equipmentVersion()).isEqualTo(2);
    assertThat(moved.equipment().entries())
        .containsExactlyInAnyOrder(
            stored(BELLY, twin),
            new SlotEntryDto(BELLY_GUN, parts.otherGun, Acquisition.LOOTED, null, List.of()),
            stored(SHIELD, parts.otherShield));
    assertThat(moved.stayed()).isEmpty();
    assertThat(moved.notes().notes())
        .extracting(LoadoutNoteDto::slot, LoadoutNoteDto::text, LoadoutNoteDto::withoutSlot)
        .containsExactly(
            tuple(BELLY, "turret", false),
            tuple(BELLY_GUN, "gun", false),
            tuple(SHIELD, "shield", false));
    assertThat(equipment.view(member.getId(), loadout.id())).isEqualTo(moved.equipment());
  }

  @Test
  void aGunThatDoesNotFitAtTheTarget_staysWithItsNote_andIsNamed() {
    save(0, entry(NOSE, twin), entry(NOSE_GUN, parts.otherGun));
    note(NOSE_GUN, "gun");
    parts.resizeItemPort(twin, "gun", 5);
    entityManager.flush();
    entityManager.clear();

    LoadoutMoveDto moved = move(1, NOSE, BELLY, false);

    assertThat(moved.equipment().entries())
        .containsExactlyInAnyOrder(stored(BELLY, twin), stored(NOSE_GUN, parts.otherGun));
    assertThat(moved.stayed())
        .singleElement()
        .satisfies(stayed -> {
          assertThat(stayed.slot()).isEqualTo(NOSE_GUN);
          assertThat(stayed.part().itemId()).isEqualTo(parts.otherGun);
        });
    assertThat(moved.notes().notes()).extracting(LoadoutNoteDto::slot).containsExactly(NOSE_GUN);
  }

  @Test
  void movingOntoASlotWithANote_keepsBothNotes() {
    save(0, entry(NOSE, twin));
    note(NOSE, "moved");
    note(BELLY, "there");

    LoadoutMoveDto moved = move(1, NOSE, BELLY, false);

    assertThat(moved.equipment().entries()).containsExactly(stored(BELLY, twin));
    assertThat(moved.notes().notes())
        .extracting(LoadoutNoteDto::slot, LoadoutNoteDto::text)
        .containsExactly(tuple(BELLY, "there"), tuple(NOSE, "moved"));
  }

  @Test
  void anEntryAtTheTarget_isReplacedOnlyWhenConfirmed_withEverythingBelowIt() {
    save(0, entry(NOSE, parts.turret), entry(BELLY, twin), entry("belly/left", parts.otherGun));

    assertRefused(
        () -> move(1, NOSE, BELLY, false),
        LoadoutProblemCode.LOADOUT_TARGET_OCCUPIED,
        BELLY,
        "belly/left");
    assertThat(move(1, NOSE, BELLY, true).equipment().entries())
        .containsExactly(stored(BELLY, parts.turret));
  }

  @Test
  void aSingleEntryAtTheTarget_isNotReplacedUnasked() {
    save(0, entry(NOSE, parts.turret), entry(BELLY, twin));

    assertRefused(
        () -> move(1, NOSE, BELLY, false), LoadoutProblemCode.LOADOUT_TARGET_OCCUPIED, BELLY);
  }

  @Test
  void anEntryWithoutASlot_canBeMoved() {
    save(0, entry(NOSE, twin), entry("nose/left", parts.otherGun));
    parts.dropPort(NOSE);

    LoadoutMoveDto moved = move(1, NOSE, BELLY, false);

    assertThat(moved.equipment().entries())
        .containsExactlyInAnyOrder(stored(BELLY, twin), stored("belly/left", parts.otherGun));
  }

  @Test
  void aTargetThatRefusesTheEntry_andASlotWithoutOne_areRefused() {
    save(0, entry(NOSE, twin));

    assertRefused(
        () -> move(1, NOSE, SHIELD, false), LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT, SHIELD);
    assertRefused(
        () -> move(1, NOSE, "nowhere", false),
        LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE,
        "nowhere");
    assertThatThrownBy(() -> move(1, SHIELD, BELLY, false)).isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> move(0, NOSE, BELLY, false))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(equipment.view(member.getId(), loadout.id()).equipmentVersion()).isEqualTo(1);
  }

  @Test
  void aWeaponAssignment_doesNotMove_andTheMoveLeavesOneAuditRow() {
    SlotAssignmentDto alone = new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP);
    equipment.save(
        member.getId(),
        loadout.id(),
        new LoadoutEquipmentRequest(0L, List.of(entry(NOSE, twin)), null, List.of(alone)));
    entityManager.flush();
    int rows = audits();

    LoadoutMoveDto moved = move(1, NOSE, BELLY, false);
    entityManager.flush();

    assertThat(moved.equipment().assignments()).containsExactly(alone);
    assertThat(audits()).isEqualTo(rows + 1);
  }

  @Test
  void aNoteWithoutASlot_isMovedAlone_butNoneThatHasOne_andNotOntoAnother() {
    LoadoutNoteDto note = note(SHIELD, "alone");
    LoadoutNoteMoveRequest toNose = new LoadoutNoteMoveRequest("Nose", note.version());
    assertRefused(
        () -> notes.move(member.getId(), loadout.id(), note.id(), toNose),
        LoadoutProblemCode.LOADOUT_NOTE_HAS_SLOT,
        SHIELD);
    parts.dropPort(SHIELD);
    note(BELLY, "there");

    assertRefused(
        () ->
            notes.move(
                member.getId(), loadout.id(), note.id(), new LoadoutNoteMoveRequest(BELLY, 0L)),
        LoadoutProblemCode.LOADOUT_TARGET_OCCUPIED,
        BELLY);
    assertRefused(
        () ->
            notes.move(
                member.getId(), loadout.id(), note.id(), new LoadoutNoteMoveRequest("tail", 0L)),
        LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE,
        "tail");
    assertThat(notes.move(member.getId(), loadout.id(), note.id(), toNose))
        .isEqualTo(new LoadoutNoteDto(note.id(), NOSE, "alone", 1, false));
    assertThatThrownBy(() -> notes.move(member.getId(), loadout.id(), note.id(), toNose))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  private int audits() {
    return LoadoutFixtures.of(context).audits(member.getId()).size();
  }

  private static void assertRefused(Runnable write, LoadoutProblemCode code, String... slots) {
    assertThatThrownBy(write::run)
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode()).isEqualTo(code);
              assertThat(refusal.getSlots()).containsExactly(slots);
            });
  }

  private LoadoutMoveDto move(long version, String from, String to, boolean replace) {
    return service.move(
        member.getId(),
        loadout.id(),
        new LoadoutMoveRequest(version, from, to, replace),
        NotesAccess.GRANTED);
  }

  private LoadoutNoteDto note(String slot, String text) {
    return notes.create(member.getId(), loadout.id(), new LoadoutNoteCreateRequest(slot, text));
  }

  private void save(long version, SlotEntryRequest... entries) {
    equipment.save(
        member.getId(),
        loadout.id(),
        new LoadoutEquipmentRequest(version, List.of(entries), null, List.of()));
  }
}
