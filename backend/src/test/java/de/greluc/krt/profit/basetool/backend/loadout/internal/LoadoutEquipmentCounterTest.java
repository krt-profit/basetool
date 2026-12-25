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
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every write of the slots, the paint or the weapon assignment of a stored loadout raises its
 * counter, on which the feed's trigger of {@code ship_loadout} relies (REQ-LXCH-003).
 */
@SpringBootTest
@Transactional
class LoadoutEquipmentCounterTest {

  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutItemReassignment reassignment;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationContext context;

  private EquipmentFixtures parts;
  private User member;
  private UUID loadout;
  private long counter;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Counted" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    parts.shipPort(null, "belly", "Turret", 3, null);
    member = hangar.user("member");
    loadout =
        commands
            .create(
                member.getId(),
                hangar.ship(member, parts.type).getId(),
                new LoadoutCreateRequest("Escort", null))
            .id();
  }

  @Test
  void everyWrite_raisesTheCounterByOne() {
    save(null, List.of(), entry(NOSE, parts.otherTurret));
    assertRaised("a slot set");
    save(parts.paint, List.of(), entry(NOSE, parts.otherTurret));
    assertRaised("the paint set");
    save(
        parts.paint,
        List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT)),
        entry(NOSE, parts.otherTurret));
    assertRaised("a weapon assigned");
    commands.moveEntry(
        member.getId(),
        loadout,
        new LoadoutMoveRequest(counter, NOSE, "belly", false),
        NotesAccess.GRANTED);
    assertRaised("an entry moved");
    reassignment.reassignGameItem(parts.paint, parts.item("Paint 2", "Paints", 1));
    entityManager.clear();
    assertRaised("a merged item");
    save(null, List.of());
    assertRaised("everything reset");
  }

  @Test
  void onlyTheKnownWriters_reachTheRowsOfTheSlots() {
    JavaClasses module =
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("de.greluc.krt.profit.basetool.backend.loadout");

    assertThat(callersOf(module, LoadoutEquipmentStore.class, Set.of("write")))
        .as("one writer that raises the counter, and two that fill a new loadout")
        .containsExactlyInAnyOrder(
            LoadoutEquipmentWriter.class.getSimpleName(),
            LoadoutService.class.getSimpleName(),
            LoadoutMementos.class.getSimpleName());
    assertThat(
            callersOf(
                module,
                LoadoutItemReassignmentRepository.class,
                Set.of("moveEntries", "movePaints")))
        .containsExactly(LoadoutItemReassignment.class.getSimpleName());
    assertThat(
            module
                .get(Loadout.class)
                .getMethod("setPaintItemId", UUID.class)
                .getCallsOfSelf()
                .stream()
                .map(call -> call.getOriginOwner().getSimpleName())
                .collect(Collectors.toSet()))
        .containsExactlyInAnyOrder(
            LoadoutService.class.getSimpleName(), LoadoutMementos.class.getSimpleName());
  }

  private static @NotNull Set<String> callersOf(
      @NotNull JavaClasses module, @NotNull Class<?> owner, @NotNull Set<String> methods) {
    return module.get(owner).getMethodCallsToSelf().stream()
        .filter(call -> methods.contains(call.getTarget().getName()))
        .map(call -> call.getOriginOwner())
        .map(JavaClass::getSimpleName)
        .filter(name -> !name.equals(owner.getSimpleName()))
        .collect(Collectors.toSet());
  }

  private void save(
      @Nullable UUID paint,
      @NotNull List<SlotAssignmentDto> assignments,
      SlotEntryRequest... entries) {
    commands.saveEquipment(
        member.getId(),
        loadout,
        new LoadoutEquipmentRequest(counter, Arrays.asList(entries), paint, assignments));
  }

  private void assertRaised(@NotNull String write) {
    long now =
        jdbc.queryForObject(
            "SELECT equipment_version FROM ship_loadout WHERE id = ?", Long.class, loadout);
    assertThat(now).as(write).isEqualTo(counter + 1);
    counter = now;
  }
}
