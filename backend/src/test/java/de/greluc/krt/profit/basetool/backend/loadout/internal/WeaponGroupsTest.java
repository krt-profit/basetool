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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.CombatQualityVectors;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemPilotControl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemPilotControlRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;

/** Covers who fires a top mount by the preset and by the member's assignment (REQ-LCALC-006). */
class WeaponGroupsTest {

  private static final CombatQualityVectors VECTORS =
      CombatQualityVectors.read("catalog-combat-quality-v2.json");

  private static final String MOUNT = "mount";
  private static final String GUN = "WeaponGun";
  private static final String TURRET = "Turret";
  private static final String TURRET_BASE = "TurretBase";
  private static final String POINT_DEFENCE = "PDCTurret";
  private static final int CREWED = 2;

  private final Map<UUID, GameItemPilotControl> stated = new HashMap<>();
  private final GameItemPilotControlRepository pilotControls =
      mock(GameItemPilotControlRepository.class);
  private final WeaponGroups groups = new WeaponGroups(pilotControls);

  @BeforeEach
  void answerWhatIsStated() {
    when(pilotControls.findAllById(any()))
        .thenAnswer(call -> {
          Iterable<UUID> asked = call.getArgument(0);
          return StreamSupport.stream(asked.spliterator(), false)
              .map(stated::get)
              .filter(Objects::nonNull)
              .toList();
        });
  }

  @TestFactory
  List<DynamicTest> thePreset_decidesEveryVectorAsTheContractDoes() {
    List<DynamicTest> tests = new ArrayList<>();
    for (JsonNode vector : VECTORS.document().path("groups")) {
      if (vector.path("override").isNull()) {
        tests.add(
            DynamicTest.dynamicTest(vector.path("slot").stringValue(), () -> checkVector(vector)));
      }
    }
    assertThat(tests).hasSize(7);
    return tests;
  }

  @Test
  void pointDefence_isAGroupOfItsOwn_whateverIsAssigned() {
    ResolvedSlot turret = part(MOUNT, TURRET, POINT_DEFENCE);
    state(turret, true);

    assertThat(firedBy(1, WeaponAssignment.PILOT, turret)).isEqualTo(WeaponAssignment.OWN_GROUP);
  }

  @Test
  void anAssignment_decidesBeforeEveryOtherRule() {
    ResolvedSlot gun = part(MOUNT, GUN, null);
    ResolvedSlot base = part(MOUNT, TURRET_BASE, null);
    ResolvedSlot forThePilot = part(MOUNT, TURRET, null);
    state(forThePilot, true);
    ResolvedSlot forAGunner = part(MOUNT, TURRET, null);
    state(forAGunner, false);

    assertThat(firedBy(1, WeaponAssignment.OWN_GROUP, gun)).isEqualTo(WeaponAssignment.OWN_GROUP);
    assertThat(firedBy(CREWED, WeaponAssignment.OWN_GROUP, forThePilot))
        .isEqualTo(WeaponAssignment.OWN_GROUP);
    assertThat(firedBy(CREWED, WeaponAssignment.PILOT, forAGunner))
        .isEqualTo(WeaponAssignment.PILOT);
    assertThat(firedBy(CREWED, WeaponAssignment.PILOT, base)).isEqualTo(WeaponAssignment.PILOT);
    assertThat(firedBy(CREWED, WeaponAssignment.OWN_GROUP, gun))
        .isEqualTo(WeaponAssignment.OWN_GROUP);
  }

  @Test
  void anUnknownCrewSize_isNoCrewOfOne() {
    ResolvedSlot base = part(MOUNT, TURRET_BASE, null);

    assertThat(firedBy(null, null, base)).isEqualTo(WeaponAssignment.OWN_GROUP);
    assertThat(firedBy(1, null, base)).isEqualTo(WeaponAssignment.PILOT);
  }

  @Test
  void aTurretWithFourGuns_isOneGroup() {
    ResolvedSlot turret =
        part(
            MOUNT,
            TURRET_BASE,
            null,
            part("mount/a", GUN, null),
            part("mount/b", GUN, null),
            part("mount/c", GUN, null),
            part("mount/d", GUN, null));

    assertThat(groups.of(loadout(turret), CREWED, Map.of()))
        .containsExactly(
            new WeaponGroups.FiredMount(new TopMount(turret, false), WeaponAssignment.OWN_GROUP));
  }

  @Test
  void onlyAMountedMount_makesTheOneAboveItAGroup() {
    ResolvedSlot gimbal = part(MOUNT, TURRET, null, part("mount/gun", GUN, null));
    ResolvedSlot emptied = part(MOUNT, TURRET, null, slot("mount/gimbal", TURRET, null, false));
    ResolvedSlot holding =
        part(
            MOUNT,
            TURRET,
            null,
            part("mount/seat", "Seat", null, part("mount/seat/gimbal", TURRET, null)));
    ResolvedSlot holdingUnknown =
        part(MOUNT, TURRET, null, slot("mount/gimbal", TURRET, null, true));

    assertThat(firedBy(CREWED, null, gimbal)).isEqualTo(WeaponAssignment.PILOT);
    assertThat(firedBy(CREWED, null, emptied)).isEqualTo(WeaponAssignment.PILOT);
    assertThat(firedBy(CREWED, null, holding)).isEqualTo(WeaponAssignment.OWN_GROUP);
    assertThat(firedBy(CREWED, null, holdingUnknown)).isEqualTo(WeaponAssignment.OWN_GROUP);
  }

  @Test
  void aTurretWhosePartIsUnknown_isJudgedByItsPort() {
    assertThat(firedBy(CREWED, null, slot(MOUNT, TURRET_BASE, null, true)))
        .isEqualTo(WeaponAssignment.OWN_GROUP);
    assertThat(firedBy(CREWED, null, slot(MOUNT, TURRET, null, true)))
        .isEqualTo(WeaponAssignment.PILOT);
  }

  @Test
  void everyMount_isAnsweredInGameOrder_withOneQuery() {
    ResolvedSlot nose = part("nose", TURRET, null);
    state(nose, false);
    ResolvedSlot left = part("Left", GUN, null);
    ResolvedSlot right = part("right", GUN, null);

    List<WeaponGroups.FiredMount> fired =
        groups.of(
            loadout(nose, left, part("shield", "Shield", null), right),
            CREWED,
            Map.of("left", new SlotAssignment("Left", WeaponAssignment.OWN_GROUP)));

    assertThat(fired)
        .extracting(mount -> mount.mount().slot().path() + " " + mount.firedBy())
        .containsExactly("nose OWN_GROUP", "Left OWN_GROUP", "right PILOT");
    verify(pilotControls, times(1)).findAllById(any());
  }

  private void checkVector(@NotNull JsonNode vector) {
    boolean pointDefence = vector.path("pdc").booleanValue();
    String path = vector.path("slot").stringValue();
    ResolvedSlot mount =
        part(
            path,
            vector.path("turretBase").booleanValue() ? TURRET_BASE : TURRET,
            pointDefence ? POINT_DEFENCE : null,
            vector.path("holdsMounts").booleanValue()
                ? part(path + "/gimbal", TURRET, null)
                : part(path + "/gun", GUN, null));
    if (!vector.path("allowVehiclePilot").isNull()) {
      state(mount, vector.path("allowVehiclePilot").booleanValue());
    }

    assertThat(firedBy(vector.path("crewSize").intValue(), null, mount))
        .isEqualTo(
            "pilot".equals(vector.path("expected").stringValue())
                ? WeaponAssignment.PILOT
                : WeaponAssignment.OWN_GROUP);
  }

  private @NotNull WeaponAssignment firedBy(
      @Nullable Integer crewSize,
      @Nullable WeaponAssignment assigned,
      @NotNull ResolvedSlot mount) {
    Map<String, SlotAssignment> assignments =
        assigned == null
            ? Map.of()
            : Map.of(SlotEntry.key(mount.path()), new SlotAssignment(mount.path(), assigned));
    return groups.of(loadout(mount), crewSize, assignments).stream()
        .collect(Collectors.collectingAndThen(Collectors.toList(), List::getFirst))
        .firedBy();
  }

  /**
   * States who fires a mounted turret.
   *
   * @param turret the slot with the turret
   * @param vehiclePilot whether the pilot can
   */
  private void state(@NotNull ResolvedSlot turret, boolean vehiclePilot) {
    UUID item = Objects.requireNonNull(turret.itemId());
    stated.put(item, new GameItemPilotControl(item, new PilotControlValues(vehiclePilot), null));
  }

  private static @NotNull ResolvedLoadout loadout(ResolvedSlot... slots) {
    return new ResolvedLoadout(List.of(slots), List.of(), null);
  }

  private static @NotNull ResolvedSlot part(
      @NotNull String path, @NotNull String type, @Nullable String subType, ResolvedSlot... below) {
    return slot(
        path,
        type,
        new LoadoutItem(UUID.randomUUID(), type, null, type, subType, 1, true, null),
        false,
        below);
  }

  /**
   * Builds a slot.
   *
   * @param path its path
   * @param type the item type its port takes
   * @param item the part, or {@code null}
   * @param unknownPart whether it holds a factory part the catalogue does not know
   * @param below the slots below
   * @return the slot
   */
  private static @NotNull ResolvedSlot slot(
      @NotNull String path,
      @NotNull String type,
      @Nullable LoadoutItem item,
      boolean unknownPart,
      ResolvedSlot... below) {
    UUID itemId = item == null ? null : item.id();
    LoadoutPort port =
        new LoadoutPort(
            path.substring(path.lastIndexOf(LoadoutPort.PATH_SEPARATOR) + 1),
            null,
            null,
            1,
            1,
            List.of(type),
            List.of(),
            List.of(),
            false,
            false,
            true,
            false,
            unknownPart ? UUID.randomUUID() : null,
            false,
            itemId,
            List.of());
    return new ResolvedSlot(
        path,
        port,
        LoadoutSlotKind.ofType(type),
        LoadoutSlotKind.ofType(type) != null,
        PartOrigin.DEFAULT,
        itemId,
        item,
        null,
        null,
        List.of(below),
        true);
  }
}
