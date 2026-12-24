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

import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** Covers what a swapped part takes over from the one it replaces (REQ-LOADOUT-006). */
@SpringBootTest
@Transactional
class LoadoutSwapServiceTest {

  @Autowired private LoadoutSwapService service;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutService loadouts;
  @Autowired private ApplicationContext context;

  private EquipmentFixtures parts;
  private User member;
  private LoadoutDto loadout;
  private UUID sameTurret;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Swapped" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    loadout =
        loadouts.create(
            member.getId(),
            hangar.ship(member, parts.type).getId(),
            new LoadoutCreateRequest("Escort", null));
    sameTurret = parts.turretWith("Same turret", 2, "GUN", "second");
  }

  @Test
  void theGunsOfATurret_becomeEntriesOfOneWithTheSamePortNames_withTheirOrigin() {
    LoadoutSwapDto plan =
        plan(
            List.of(
                new SlotEntryRequest(NOSE_GUN, parts.otherGun, Acquisition.LOOTED, null, null),
                entry(SHIELD, parts.otherShield)),
            entry(NOSE, sameTurret));

    assertThat(plan.entries())
        .containsExactlyInAnyOrder(
            stored(NOSE, sameTurret),
            new SlotEntryDto("nose/GUN", parts.otherGun, Acquisition.LOOTED, null, List.of()),
            stored(SHIELD, parts.otherShield));
    assertThat(plan.dropped()).isEmpty();
  }

  @Test
  void aFactoryGun_isTakenOverAsAnEntry() {
    LoadoutSwapDto plan = plan(List.of(), entry(NOSE, sameTurret));

    assertThat(plan.entries())
        .containsExactlyInAnyOrder(stored(NOSE, sameTurret), stored("nose/GUN", parts.gun));
  }

  @Test
  void aGunTheNewTurretHasNoPortFor_orRefuses_isDroppedAndNamed() {
    UUID bigPorts = parts.turretWith("Big ports", 5, "gun");

    for (UUID turret : List.of(parts.otherTurret, bigPorts)) {
      LoadoutSwapDto plan = plan(List.of(entry(NOSE_GUN, parts.otherGun)), entry(NOSE, turret));

      assertThat(plan.entries()).containsExactly(stored(NOSE, turret));
      assertThat(plan.dropped())
          .singleElement()
          .satisfies(dropped -> {
            assertThat(dropped.slot()).isEqualTo(NOSE_GUN);
            assertThat(dropped.part()).isNotNull();
            assertThat(dropped.part().itemId()).isEqualTo(parts.otherGun);
          });
    }
  }

  @Test
  void anEmptiedGun_isNoPart_andAnEntryWithoutASlotStaysAsItWas() {
    LoadoutSwapDto plan =
        plan(
            List.of(entry(NOSE_GUN, null), entry("nose/left", parts.otherGun)),
            entry(NOSE, sameTurret));

    assertThat(plan.entries())
        .containsExactlyInAnyOrder(stored(NOSE, sameTurret), stored("nose/left", parts.otherGun));
    assertThat(plan.dropped()).isEmpty();
  }

  @Test
  void thePlan_storesNothing_andItsEntriesCanBeSaved() {
    LoadoutSwapDto plan = plan(List.of(entry(NOSE_GUN, parts.otherGun)), entry(NOSE, sameTurret));
    assertThat(equipment.view(member.getId(), loadout.id()).entries()).isEmpty();
    assertThat(equipment.view(member.getId(), loadout.id()).equipmentVersion()).isZero();

    LoadoutEquipmentDto saved =
        equipment.save(
            member.getId(),
            loadout.id(),
            new LoadoutEquipmentRequest(
                0L,
                plan.entries().stream()
                    .map(planned ->
                        new SlotEntryRequest(
                            planned.slot(),
                            planned.itemId(),
                            planned.acquisition(),
                            planned.blueprintGuid(),
                            planned.qualities()))
                    .toList(),
                null,
                List.of()));

    assertThat(saved.entries()).containsExactlyInAnyOrderElementsOf(plan.entries());
  }

  @Test
  void aPartTheSlotRefuses_isRefusedAsOnASave() {
    assertRefused(entry(NOSE, parts.gun), LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT);
    assertRefused(entry("tail", parts.gun), LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE);
    assertThatThrownBy(() -> plan(List.of(), entry(NOSE, UUID.randomUUID())))
        .isInstanceOf(NotFoundException.class);
    parts.retire(parts.otherTurret);
    assertThatThrownBy(() -> plan(List.of(), entry(NOSE, parts.otherTurret)))
        .isInstanceOf(RetiredGameItemException.class);
  }

  private void assertRefused(SlotEntryRequest swap, LoadoutProblemCode code) {
    assertThatThrownBy(() -> plan(List.of(), swap))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode()).isEqualTo(code);
              assertThat(refusal.getSlots()).containsExactly(swap.slot());
            });
  }

  private LoadoutSwapDto plan(List<SlotEntryRequest> entries, SlotEntryRequest swap) {
    return service.plan(member.getId(), loadout.id(), new LoadoutSwapRequest(entries, swap));
  }
}
