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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** Covers who fires the top mounts of a loadout (REQ-LOADOUT-010). */
@SpringBootTest
@Transactional
class LoadoutWeaponAssignmentTest {

  /** The stored values of a factory part that states none. */
  private static final String NO_VALUES = "{\"stats\": {}, \"facts\": {}, \"fireModes\": []}";

  private static final SlotAssignmentDto NOSE_ALONE =
      new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP);

  @Autowired private LoadoutEquipmentService service;
  @Autowired private LoadoutViewService views;
  @Autowired private LoadoutService loadouts;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;

  private EquipmentFixtures parts;
  private User member;
  private LoadoutDto loadout;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Fired" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    loadout =
        loadouts.create(
            member.getId(),
            hangar.ship(member, parts.type).getId(),
            new LoadoutCreateRequest("Escort", null));
  }

  @Test
  void anAssignment_isStoredInTheCataloguesSpelling_andCountsOnItsTopMountAlone() {
    LoadoutEquipmentDto saved =
        save(0, List.of(), new SlotAssignmentDto("Nose", WeaponAssignment.OWN_GROUP));

    assertThat(saved.assignments()).containsExactly(NOSE_ALONE);
    assertThat(service.view(member.getId(), loadout.id())).isEqualTo(saved);
    assertThat(slot(NOSE).weaponAssignable()).isTrue();
    assertThat(slot(NOSE).weaponAssignment()).isEqualTo(WeaponAssignment.OWN_GROUP);
    assertThat(slot(NOSE_GUN).weaponAssignable()).isFalse();
    assertThat(slot(NOSE_GUN).weaponAssignment()).isNull();
    assertThat(slot(SHIELD).weaponAssignable()).isFalse();
  }

  @Test
  void anAssignment_staysThroughASwap_andIsRemovedByTheDefault() {
    save(0, List.of(), NOSE_ALONE);

    LoadoutEquipmentDto swapped = save(1, List.of(entry(NOSE, parts.otherTurret)), NOSE_ALONE);
    assertThat(swapped.assignments()).containsExactly(NOSE_ALONE);
    assertThat(slot(NOSE).weaponAssignment()).isEqualTo(WeaponAssignment.OWN_GROUP);

    assertThat(save(2, List.of(entry(NOSE, parts.otherTurret))).assignments()).isEmpty();
    assertThat(slot(NOSE).weaponAssignment()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {NOSE_GUN, SHIELD, "wing", "tail", "nowhere"})
  void aSlotThatIsNoTopMountOfItsOwn_takesNoAssignment(String path) {
    assertNotAssignable(List.of(), path);
  }

  @Test
  void pointDefence_takesNoAssignment_andAnEmptiedMountNeither() {
    assertNotAssignable(List.of(entry(NOSE, parts.pointDefence("PDC", 3))), NOSE);
    assertNotAssignable(List.of(entry(NOSE, null)), NOSE);
  }

  @Test
  void aFactoryTurretThatIsNoItem_isJudgedByItsOwnType() {
    parts.factoryPart("pdc", List.of("Turret"), "Turret.PDCTurret", NO_VALUES);
    parts.factoryPart("bay", List.of("Turret", "Module"), "Module", NO_VALUES);
    parts.factoryPart("either", List.of("Turret", "Module"), null, NO_VALUES);
    parts.factoryPart("remote", List.of("Turret"), "Turret.GunTurret", NO_VALUES);

    assertNotAssignable(List.of(), "pdc");
    assertNotAssignable(List.of(), "bay");
    assertNotAssignable(List.of(), "either");
    save(0, List.of(), new SlotAssignmentDto("remote", WeaponAssignment.PILOT));
    assertThat(slot("remote").weaponAssignment()).isEqualTo(WeaponAssignment.PILOT);
    assertThat(slot("pdc").weaponAssignable()).isFalse();
  }

  @Test
  void anAssignment_whoseMountHoldsNoWeapon_staysStored_butDoesNotCount() {
    save(0, List.of(), NOSE_ALONE);

    save(1, List.of(entry(NOSE, null)), NOSE_ALONE);
    assertThat(slot(NOSE).weaponAssignment()).isNull();
    save(2, List.of(entry(NOSE, parts.pointDefence("PDC", 3))), NOSE_ALONE);
    assertThat(slot(NOSE).weaponAssignable()).isFalse();
    assertThat(slot(NOSE).weaponAssignment()).isNull();

    save(3, List.of(), NOSE_ALONE);
    assertThat(slot(NOSE).weaponAssignment()).isEqualTo(WeaponAssignment.OWN_GROUP);
  }

  @Test
  void anAssignment_whoseSlotIsGone_blocksNoOtherSave_andIsNotReported() {
    save(0, List.of(), NOSE_ALONE);
    parts.dropPort(NOSE);

    LoadoutEquipmentDto saved = save(1, List.of(entry(SHIELD, parts.otherShield)), NOSE_ALONE);

    assertThat(saved.assignments()).containsExactly(NOSE_ALONE);
    assertThat(views.view(member.getId(), loadout.id()).withoutSlot()).isEmpty();
  }

  @Test
  void oneSlotAssignedTwice_isRefused() {
    assertThatThrownBy(() ->
            save(0, List.of(), NOSE_ALONE, new SlotAssignmentDto("NOSE", WeaponAssignment.PILOT)))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode())
                  .isEqualTo(LoadoutProblemCode.LOADOUT_SLOT_NAMED_TWICE);
              assertThat(refusal.getSlots()).containsExactly("NOSE");
            });
  }

  @Test
  void aChangedAssignment_raisesTheSharedCounter_andItsAuditRowTellsThatItChangedOnly() {
    parts.importBuild("1.2.3");
    LoadoutEquipmentDto saved = save(0, List.of(), NOSE_ALONE);
    LoadoutEquipmentDto again = save(1, List.of(), NOSE_ALONE);
    entityManager.flush();

    assertThat(saved.equipmentVersion()).isEqualTo(1);
    assertThat(saved.buildVersion()).isEqualTo("1.2.3");
    assertThat(again).isEqualTo(saved);
    assertThat(LoadoutFixtures.of(context).audits(member.getId()).toString())
        .containsOnlyOnce("assignmentChanged=true")
        .doesNotContain(NOSE)
        .doesNotContain("OWN_GROUP");
  }

  @Test
  void aCopy_takesTheAssignmentsAlong() {
    save(0, List.of(), NOSE_ALONE);

    LoadoutDto copy =
        loadouts
            .copy(
                member.getId(),
                loadout.id(),
                new LoadoutCopyRequest("Escort 2"),
                NotesAccess.GRANTED)
            .loadout();

    assertThat(service.view(member.getId(), copy.id()).assignments()).containsExactly(NOSE_ALONE);
  }

  private void assertNotAssignable(List<SlotEntryRequest> entries, String path) {
    assertThatThrownBy(() -> save(0, entries, new SlotAssignmentDto(path, WeaponAssignment.PILOT)))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode())
                  .isEqualTo(LoadoutProblemCode.LOADOUT_SLOT_NOT_ASSIGNABLE);
              assertThat(refusal.getSlots()).containsExactly(path);
            });
  }

  private ResolvedSlotDto slot(String path) {
    return views.view(member.getId(), loadout.id()).slots().stream()
        .filter(slot -> slot.path().equals(path))
        .findFirst()
        .orElseThrow();
  }

  private LoadoutEquipmentDto save(
      long version, List<SlotEntryRequest> entries, SlotAssignmentDto... assignments) {
    return service.save(
        member.getId(),
        loadout.id(),
        new LoadoutEquipmentRequest(version, entries, null, List.of(assignments)));
  }
}
