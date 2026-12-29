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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDraft;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** A loadout created with its slots is stored whole or not at all (REQ-LXCH-006). */
@SpringBootTest
class LoadoutDraftServiceTest {

  @Autowired private LoadoutBatch batch;
  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;
  @Autowired private ApplicationContext context;

  /** Removes the member, the ship type and the items with everything that names them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private EquipmentFixtures parts;
  private UUID member;
  private UUID ship;

  @BeforeEach
  void seed() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("Draft" + UUID.randomUUID()).withCommitted(committed);
    parts = new EquipmentFixtures(context, hangar);
    parts.recordIn(committed);
    var owner = hangar.user("member");
    member = owner.getId();
    ship = hangar.ship(owner, parts.type).getId();
  }

  @Test
  void aDraftWithSlots_isStoredWithThem() {
    LoadoutDto created =
        commands.createFilled(member, ship, draft("Escort", entry(NOSE, parts.turret)));

    LoadoutEquipmentDto sets = equipment.view(member, created.id());
    assertThat(sets.entries()).extracting(SlotEntryDto::slot).containsExactly(NOSE);
    assertThat(sets.equipmentVersion()).isEqualTo(1);
  }

  @Test
  void aDraftWithoutSlots_isAnEmptyLoadout() {
    LoadoutDto created = commands.createFilled(member, ship, draft("Escort"));

    LoadoutEquipmentDto sets = equipment.view(member, created.id());
    assertThat(sets.entries()).isEmpty();
    assertThat(sets.equipmentVersion()).isZero();
  }

  @Test
  void aRefusedSlot_leavesNoLoadout_andNamesEverySlot() {
    LoadoutAttempt<LoadoutDto> refused =
        attempted(draft("Escort", entry(NOSE_GUN, parts.shield), entry(SHIELD, parts.gun)));

    assertThat(((LoadoutAttempt.Refused<LoadoutDto>) refused).slots())
        .containsExactlyInAnyOrder(NOSE_GUN, SHIELD);
    assertThat(names()).isEmpty();
  }

  @Test
  void aTakenName_leavesNoSecondLoadout() {
    commands.create(member, ship, new LoadoutCreateRequest("Escort", null));

    assertThat(attempted(draft("ESCORT", entry(NOSE, parts.turret))))
        .isEqualTo(new LoadoutAttempt.Refused<>(LoadoutProblemCode.LOADOUT_NAME_TAKEN, List.of()));
    assertThat(names()).containsExactly("Escort");
  }

  @Test
  void aMissingName_andTooManySlots_areRefused() {
    assertThat(attempted(draft("")))
        .isEqualTo(
            new LoadoutAttempt.Refused<>(LoadoutProblemCode.LOADOUT_NAME_NOT_ALLOWED, List.of()));
    SlotEntryRequest[] tooMany =
        IntStream.rangeClosed(0, 500)
            .mapToObj(number -> entry("slot" + number, null))
            .toArray(SlotEntryRequest[]::new);
    assertThat(attempted(draft("Escort", tooMany)))
        .isEqualTo(
            new LoadoutAttempt.Refused<>(LoadoutProblemCode.LOADOUT_TOO_MANY_SLOTS, List.of()));
    assertThat(names()).isEmpty();
  }

  private @NotNull LoadoutAttempt<LoadoutDto> attempted(@NotNull LoadoutDraft draft) {
    return Objects.requireNonNull(
        transactions.execute(_ -> batch.attempt(c -> c.createFilled(member, ship, draft))));
  }

  private @NotNull List<String> names() {
    return jdbc.queryForList("SELECT name FROM ship_loadout WHERE ship_id = ?", String.class, ship);
  }

  private static @NotNull LoadoutDraft draft(
      @NotNull String name, @NotNull SlotEntryRequest... entries) {
    return new LoadoutDraft(
        new LoadoutCreateRequest(name, null), null, List.of(entries), List.of());
  }
}
