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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCounters;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryStatus;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutView;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedSlotView;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotName;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPosition;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponMountView;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/**
 * Covers the resolved loadout other modules read, which shows what the editor shows (REQ-LXCH-004,
 * REQ-LOADOUT-024).
 */
@SpringBootTest
@Transactional
class ResolvedLoadoutServiceTest {

  @Autowired private ResolvedLoadoutReader reader;
  @Autowired private LoadoutViewService editor;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User member;
  private UUID loadout;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Resolved" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    loadout =
        loadouts
            .create(
                member.getId(),
                hangar.ship(member, parts.type).getId(),
                new LoadoutCreateRequest("Escort", null))
            .id();
  }

  @Test
  void everyLoadout_readsAsTheEditorShowsIt() {
    assertAgreesWithTheEditor();

    save(
        0,
        parts.paint,
        List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP)),
        entry(NOSE, parts.otherTurret),
        entry("nose/left", parts.otherGun),
        entry(SHIELD, null));
    assertAgreesWithTheEditor();

    parts.changePort(NOSE, 1, parts.turret);
    parts.retire(parts.paint);
    entityManager.clear();
    assertAgreesWithTheEditor();
    assertThat(read().paint().status()).isEqualTo(LoadoutEntryStatus.ITEM_RETIRED);
  }

  @Test
  void aFactoryPart_namesWhyItStandsIn() {
    save(0, null, List.of(), entry(NOSE, parts.otherTurret), entry(SHIELD, parts.otherShield));
    assertThat(slot(SHIELD).memberSet()).isTrue();
    assertThat(slot(SHIELD).standIn()).isNull();
    assertThat(slot("cooler").memberSet()).isFalse();
    assertThat(slot("cooler").standIn()).isNull();

    parts.retire(parts.otherTurret);
    parts.changePort(SHIELD, 4, parts.shield);
    entityManager.clear();

    assertThat(slot(NOSE).standIn()).isEqualTo(StandInReason.PART_RETIRED);
    assertThat(slot(NOSE).memberSet()).isFalse();
    assertThat(slot(NOSE).part().itemId()).isEqualTo(parts.turret);
    assertThat(slot(SHIELD).standIn()).isEqualTo(StandInReason.PART_DOES_NOT_FIT);
  }

  @Test
  void aSlotsName_isItsKindItsPositionsAndANumberAmongItsEquals() {
    parts.shipPort(null, "hardpoint_missile_wingLeft_01", "Missile", 1, null);
    parts.shipPort(null, "hardpoint_missile_wingLeft_02", "Missile", 1, null);
    parts.shipPort(null, "hardpoint_missile_left_wing", "Missile", 1, null);
    parts.shipPort(null, "strange", "Missile", 1, null);

    assertThat(slot("hardpoint_missile_wingLeft_01").name())
        .isEqualTo(missile(1, SlotPosition.WING, SlotPosition.LEFT));
    assertThat(slot("hardpoint_missile_wingLeft_02").name())
        .isEqualTo(missile(2, SlotPosition.WING, SlotPosition.LEFT));
    assertThat(slot("hardpoint_missile_left_wing").name())
        .isEqualTo(missile(null, SlotPosition.LEFT, SlotPosition.WING));
    assertThat(slot("strange").name()).isEqualTo(missile(null));
    assertThat(slot(NOSE).name())
        .isEqualTo(new SlotName(LoadoutSlotKind.TURRET, List.of(SlotPosition.NOSE), null));
    assertThat(slot(NOSE_GUN).name())
        .isEqualTo(new SlotName(LoadoutSlotKind.WEAPON_GUN, List.of(), null));
    assertThat(read().slots())
        .extracting(slot -> List.of(String.valueOf(slot.parentPath()), slot.name()))
        .doesNotHaveDuplicates();
  }

  @Test
  void torpedoBays_remoteTurrets_andPointDefence_areNumberedAmongTheEqualsOfTheirKind() {
    UUID pointDefence = parts.pointDefence("Point defence", 3);
    parts.shipPort(null, "hardpoint_missile_left", "MissileLauncher", 3, null);
    parts.shipPort(null, "hardpoint_torpedo_left", "MissileLauncher", 9, null);
    parts.shipPort(null, "hardpoint_torpedo_right", "MissileLauncher", 9, null);
    parts.shipPort(null, "turret_top", "Turret", 3, parts.turret);
    parts.shipPort(null, "remote_turret_top", "Turret", 3, parts.turret);
    parts.shipPort(null, "pdc_top", "Turret", 3, pointDefence);
    parts.shipPort(null, "pdc_bottom", "Turret", 3, pointDefence);

    assertThat(slot("hardpoint_missile_left").name())
        .isEqualTo(name(LoadoutSlotKind.MISSILE_LAUNCHER, 1, SlotPosition.LEFT));
    assertThat(slot("hardpoint_torpedo_left").name())
        .isEqualTo(name(LoadoutSlotKind.MISSILE_LAUNCHER, 2, SlotPosition.LEFT));
    assertThat(slot("hardpoint_torpedo_right").name())
        .isEqualTo(name(LoadoutSlotKind.MISSILE_LAUNCHER, null, SlotPosition.RIGHT));
    assertThat(slot("turret_top").name())
        .isEqualTo(name(LoadoutSlotKind.TURRET, 1, SlotPosition.TOP));
    assertThat(slot("remote_turret_top").name())
        .isEqualTo(name(LoadoutSlotKind.TURRET, 2, SlotPosition.TOP));
    assertThat(slot("pdc_top").name()).isEqualTo(name(LoadoutSlotKind.TURRET, 3, SlotPosition.TOP));
    assertThat(slot("pdc_bottom").name())
        .isEqualTo(name(LoadoutSlotKind.TURRET, null, SlotPosition.BOTTOM));
  }

  @Test
  void aTopMount_saysWhoFiresIt_andPointDefenceTakesNoAssignment() {
    save(0, null, List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT)));
    assertThat(slot(NOSE).mount())
        .isEqualTo(
            new WeaponMountView(false, true, WeaponAssignment.PILOT, WeaponAssignment.PILOT));
    assertThat(slot(NOSE_GUN).mount()).isNull();
    assertThat(slot(SHIELD).mount()).isNull();

    UUID pointDefence = parts.pointDefence("Point defence", 3);
    parts.changePort(NOSE, 3, pointDefence);
    entityManager.clear();

    assertThat(slot(NOSE).mount())
        .isEqualTo(new WeaponMountView(true, false, null, WeaponAssignment.OWN_GROUP));
  }

  @Test
  void withoutAnAssignment_thePresetAndTheCrewSayWhoFiresATopMount() {
    parts.changePort(NOSE, 3, parts.item("Turret base", "TurretBase", 3));
    crew(4);
    assertThat(slot(NOSE).mount())
        .isEqualTo(new WeaponMountView(false, true, null, WeaponAssignment.OWN_GROUP));

    crew(1);
    assertThat(slot(NOSE).mount())
        .isEqualTo(new WeaponMountView(false, true, null, WeaponAssignment.PILOT));
  }

  @Test
  void aForeignLoadout_andAnUnknownOne_areBothMissing() {
    User stranger = hangar.user("stranger");

    assertThat(reader.read(stranger.getId(), loadout)).isEmpty();
    assertThat(reader.read(member.getId(), UUID.randomUUID())).isEmpty();
  }

  @Test
  void aDormantLoadout_hasNoSlots() {
    save(0, parts.paint, List.of(), entry(SHIELD, parts.otherShield));
    hangar.markConcept(parts.type);
    entityManager.flush();
    entityManager.clear();

    ResolvedLoadoutView read = read();

    assertThat(read.dormant()).isTrue();
    assertThat(read.slots()).isEmpty();
    assertThat(read.counters()).isEqualTo(new LoadoutCounters(0, 1, 0));
    assertThat(read.paint().status()).isNull();
  }

  private void assertAgreesWithTheEditor() {
    LoadoutViewDto shown = editor.view(member.getId(), loadout);
    ResolvedLoadoutView read = read();

    assertThat(read.shipId()).isEqualTo(shown.shipId());
    assertThat(read.dormant()).isEqualTo(shown.dormant());
    assertThat(read.counters().equipment()).isEqualTo(shown.equipmentVersion());
    assertThat(read.paint() == null ? null : read.paint().part())
        .isEqualTo(shown.paint() == null ? null : shown.paint().part());
    assertThat(read.slots()).hasSameSizeAs(shown.slots()).isNotEmpty();
    for (int index = 0; index < shown.slots().size(); index++) {
      assertSame(read.slots().get(index), shown.slots().get(index));
    }
  }

  private static void assertSame(@NotNull ResolvedSlotView read, @NotNull ResolvedSlotDto shown) {
    assertThat(read)
        .usingRecursiveComparison()
        .comparingOnlyFields(
            "path",
            "parentPath",
            "minSize",
            "maxSize",
            "fixed",
            "pathShared",
            "part",
            "unknownPart")
        .isEqualTo(shown);
    assertThat(read.name().kind()).isEqualTo(shown.kind());
    assertThat(read.memberSet()).isEqualTo(shown.origin() == PartOrigin.ENTRY);
    assertThat(read.standIn() != null).isEqualTo(shown.origin() == PartOrigin.STAND_IN);
    assertThat(read.mount() != null && read.mount().assignable())
        .isEqualTo(shown.weaponAssignable());
    assertThat(read.mount() == null ? null : read.mount().assignment())
        .isEqualTo(shown.weaponAssignment());
  }

  private static @NotNull SlotName missile(@Nullable Integer number, SlotPosition... positions) {
    return name(LoadoutSlotKind.MISSILE, number, positions);
  }

  private static @NotNull SlotName name(
      @NotNull LoadoutSlotKind kind, @Nullable Integer number, SlotPosition... positions) {
    return new SlotName(kind, List.of(positions), number);
  }

  private @NotNull ResolvedLoadoutView read() {
    return reader.read(member.getId(), loadout).orElseThrow();
  }

  private @NotNull ResolvedSlotView slot(@NotNull String path) {
    return read().slots().stream()
        .filter(slot -> slot.path().equals(path))
        .findFirst()
        .orElseThrow();
  }

  private void crew(int size) {
    entityManager
        .createNativeQuery("UPDATE ship_type SET crew_max = :crew WHERE id = :type")
        .setParameter("crew", size)
        .setParameter("type", parts.type.getId())
        .executeUpdate();
    entityManager.clear();
  }

  private void save(
      long seen,
      @Nullable UUID paint,
      @NotNull List<SlotAssignmentDto> assignments,
      SlotEntryRequest... entries) {
    equipment.save(
        member.getId(),
        loadout,
        new LoadoutEquipmentRequest(seen, List.of(entries), paint, assignments));
  }
}
