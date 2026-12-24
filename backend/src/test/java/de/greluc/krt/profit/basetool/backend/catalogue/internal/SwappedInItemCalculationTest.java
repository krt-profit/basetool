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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculationRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutCalculationService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutResourcesDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SumState;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * An item a member puts on a slot brings its own fixed parts, and the calculator knows them from
 * the import on (REQ-P4K-123, REQ-LCALC-003).
 */
@SpringBootTest
@Transactional
class SwappedInItemCalculationTest {

  private static final String NOSE = "hardpoint_weapon_class2_nose";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private GameItemRepository items;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private LoadoutCalculationService calculation;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;

  private final UUID mounted = UUID.randomUUID();
  private final UUID part = UUID.randomUUID();
  private final UUID nested = UUID.randomUUID();

  @Test
  void aGunWithItsBarrelParts_leavesPowerAndCoolantComplete() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kItemsWithParts.playerItem(root, mounted, "WeaponGun", 4);
    P4kItemsWithParts.part(root, part, "WeaponAttachment");
    P4kItemsWithParts.part(root, nested, "WeaponAttachment");
    P4kItemsWithParts.mounting(root, mounted, List.of(part, nested));

    LoadoutResourcesDto resources = swappedIn(root);

    assertThat(resources.power().drawn().missing()).isEmpty();
    assertThat(resources.power().drawn().state()).isEqualTo(SumState.COMPLETE);
    assertThat(resources.cooling().drawn().state()).isEqualTo(SumState.COMPLETE);
  }

  @Test
  void aCargoModule_bringsTheCapacityOfItsGrid() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kItemsWithParts.playerItem(root, mounted, "Module", 4);
    P4kItemsWithParts.part(root, part, "CargoGrid");
    P4kItemsWithParts.mounting(root, mounted, List.of(part));
    P4kValueRows.grid(root, part, P4kCells.number(16), P4kCells.cell("false"));
    ObjectNode nose =
        P4kReducedRecords.port(
            P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP), NOSE);
    P4kItemsWithParts.takes(nose, "Module");

    LoadoutResourcesDto resources = swappedIn(root);

    assertThat(resources.cargo()).isNotNull();
    assertThat(resources.cargo().state()).isEqualTo(SumState.COMPLETE);
    assertThat(resources.cargo().value()).isEqualTo(16.0);
  }

  /**
   * Imports a catalogue and calculates the player ship with the item on its nose.
   *
   * @param root the catalogue
   * @return the resources
   */
  private @NotNull LoadoutResourcesDto swappedIn(@NotNull ObjectNode root) {
    new P4kImportRuns(service, jobRepository).apply(P4kTestCatalogues.bytes(root), true);
    entityManager.flush();
    entityManager.clear();
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Swapped" + UUID.randomUUID());
    User member = hangar.user("member");
    Ship ship =
        hangar.ship(member, shipTypes.findByP4kUuid(P4kTestCatalogues.PLAYER_SHIP).orElseThrow());
    UUID item = items.findByP4kUuid(mounted).orElseThrow().getId();
    entityManager.flush();
    return calculation
        .calculate(
            member.getId(),
            ship.getId(),
            new LoadoutCalculationRequest(
                List.of(new SlotEntryRequest(NOSE, item, null, null, null))))
        .values()
        .resources();
  }
}
