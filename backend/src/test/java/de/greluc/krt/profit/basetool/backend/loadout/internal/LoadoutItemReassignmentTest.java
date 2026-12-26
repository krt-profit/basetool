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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ItemReconciliationService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/** An item merge moves the slots and paints of the loadouts (REQ-LOADOUT-020). */
@SpringBootTest
@Transactional
class LoadoutItemReassignmentTest {

  @Autowired private LoadoutItemReassignment participant;
  @Autowired private LoadoutEquipmentService service;
  @Autowired private LoadoutService loadouts;
  @Autowired private ItemReconciliationService reconciliation;
  @Autowired private GameItemRepository items;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationContext context;

  private EquipmentFixtures parts;
  private User member;
  private LoadoutDto loadout;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Reassign" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    loadout =
        loadouts.create(
            member.getId(),
            hangar.ship(member, parts.type).getId(),
            new LoadoutCreateRequest("Escort", null));
  }

  @Test
  void everyEntryAndPaint_namesTheSurvivor_andAnOpenEditorIsStale() {
    save(0, parts.paint, parts.otherShield);
    UUID survivor = parts.item("Survivor", "Shield", 1);
    UUID survivingPaint = parts.item("Surviving paint", "Paints", 1);

    assertThat(participant.referencedGameItems(Set.of(parts.otherShield, parts.paint, survivor)))
        .containsExactlyInAnyOrder(parts.otherShield, parts.paint);
    assertThat(participant.reassignGameItem(parts.otherShield, survivor)).isEqualTo(1);
    assertThat(participant.reassignGameItem(parts.paint, survivingPaint)).isEqualTo(1);
    entityManager.clear();

    LoadoutEquipmentDto moved = service.view(member.getId(), loadout.id());
    assertThat(moved.entries())
        .containsExactly(EquipmentFixtures.stored(EquipmentFixtures.SHIELD, survivor));
    assertThat(moved.paintItemId()).isEqualTo(survivingPaint);
    assertThat(moved.equipmentVersion()).isEqualTo(3);
    assertThatThrownBy(() -> save(1, null, parts.shield))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(participant.referencedGameItems(Set.of(parts.otherShield, parts.paint))).isEmpty();
  }

  @Test
  void aMergeOfAnItemNoLoadoutNames_changesNone() {
    save(0, null, parts.otherShield);

    assertThat(participant.reassignGameItem(parts.gun, parts.otherGun)).isZero();
    assertThat(participant.referencedGameItems(Set.of())).isEmpty();

    assertThat(service.view(member.getId(), loadout.id()).equipmentVersion()).isEqualTo(1);
  }

  @Test
  void aMergeOfTheCatalogue_movesThePartAndThePaint_andKeepsTheSurvivorManaged() {
    save(0, parts.paint, parts.otherShield);
    UUID survivor = parts.item("Survivor", "Shield", 1);
    UUID survivingPaint = parts.item("Surviving paint", "Paints", 1);

    assertThat(isMergedItemManaged(parts.otherShield, survivor)).isTrue();
    assertThat(isMergedItemManaged(parts.paint, survivingPaint)).isTrue();

    entityManager.clear();
    LoadoutEquipmentDto moved = service.view(member.getId(), loadout.id());
    assertThat(moved.entries())
        .containsExactly(EquipmentFixtures.stored(EquipmentFixtures.SHIELD, survivor));
    assertThat(moved.paintItemId()).isEqualTo(survivingPaint);
    assertThat(moved.equipmentVersion()).isEqualTo(3);
    assertThat(items.existsById(parts.otherShield)).isFalse();
    assertThat(items.existsById(parts.paint)).isFalse();
  }

  /**
   * Merges two items as the item sync does.
   *
   * @param retired the item that goes
   * @param survivor the item that stays
   * @return whether the item the merge hands back to the sync is still managed
   */
  private boolean isMergedItemManaged(UUID retired, UUID survivor) {
    entityManager.flush();
    String name = parts.twins(retired, survivor);
    entityManager.clear();
    GameItem merged =
        reconciliation.mergeExisting(
            items.findById(survivor).orElseThrow(),
            retired,
            UUID.randomUUID(),
            new ItemReconciliationService.WikiIdentity(name, GameItemKind.GENERIC, null, null));
    return entityManager.contains(merged);
  }

  private void save(long version, UUID paint, UUID shield) {
    service.save(
        member.getId(),
        loadout.id(),
        new LoadoutEquipmentRequest(
            version,
            List.of(EquipmentFixtures.entry(EquipmentFixtures.SHIELD, shield)),
            paint,
            List.of()));
  }
}
