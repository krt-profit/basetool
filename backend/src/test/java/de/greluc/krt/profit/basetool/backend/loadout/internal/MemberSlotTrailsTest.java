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
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSlotTrailReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotName;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPosition;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotStep;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** Covers the names of slots outside the slot table (REQ-LOADOUT-019, REQ-LOADOUT-030). */
@SpringBootTest
@Transactional
class MemberSlotTrailsTest {

  @Autowired private LoadoutSlotTrailReader reader;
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
    hangar = HangarFixtures.of(context).withTag("Trail" + UUID.randomUUID());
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
  void aSlot_isNamedAfterTheSlotsAboveIt_andKeepsThePathItWasAskedBy() {
    assertThat(trails(NOSE, "Nose/Gun"))
        .isEqualTo(
            Map.of(NOSE, List.of(nose(null)), "Nose/Gun", List.of(nose(null), gun(NOSE_GUN))));
  }

  @Test
  void aSlotBelowAPartOfTheMember_isNamed_andAPortWithoutASlotIsAbsent() {
    equipment.save(
        member.getId(),
        loadout,
        new LoadoutEquipmentRequest(0L, List.of(entry(NOSE, parts.otherTurret)), null, List.of()));
    entityManager.flush();

    assertThat(trails("nose/left", NOSE_GUN, "tail", "seat", "gone"))
        .isEqualTo(Map.of("nose/left", List.of(nose(null), gun("nose/left", SlotPosition.LEFT))));
  }

  @Test
  void aSlot_carriesTheSubtypeOfItsPart() {
    parts.changePort(NOSE, 3, parts.pointDefence("Point defence", 3));

    assertThat(trails(NOSE)).isEqualTo(Map.of(NOSE, List.of(nose("PDCTurret"))));
  }

  @Test
  void aForeignLoadout_anUnknownOneAndADormantOne_areAbsent() {
    User stranger = hangar.user("stranger");
    assertThat(reader.of(stranger.getId(), Map.of(loadout, Set.of(NOSE)))).isEmpty();
    assertThat(reader.of(member.getId(), Map.of(UUID.randomUUID(), Set.of(NOSE)))).isEmpty();
    assertThat(reader.of(member.getId(), Map.of())).isEmpty();

    hangar.markConcept(parts.type);
    entityManager.flush();
    entityManager.clear();

    assertThat(reader.of(member.getId(), Map.of(loadout, Set.of(NOSE)))).isEmpty();
  }

  @Test
  void moreLoadoutsThanOneReadAnswers_areRefused() {
    Map<UUID, Set<String>> tooMany =
        Stream.generate(UUID::randomUUID)
            .limit(MemberLoadoutReader.MAX_LOADOUTS + 1L)
            .collect(Collectors.toMap(id -> id, _ -> Set.of(NOSE)));

    assertThatThrownBy(() -> reader.of(member.getId(), tooMany))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private @NotNull Map<String, List<SlotStep>> trails(@NotNull String... paths) {
    return reader.of(member.getId(), Map.of(loadout, Set.of(paths))).get(loadout);
  }

  private static @NotNull SlotStep nose(@Nullable String partSubType) {
    return new SlotStep(
        NOSE, new SlotName(LoadoutSlotKind.TURRET, List.of(SlotPosition.NOSE), null), partSubType);
  }

  private static @NotNull SlotStep gun(@NotNull String path, SlotPosition... positions) {
    return new SlotStep(
        path, new SlotName(LoadoutSlotKind.WEAPON_GUN, List.of(positions), null), null);
  }
}
