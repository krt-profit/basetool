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
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutTakeOverProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutTakeOverRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/** Covers taking a shared loadout over (REQ-LOADOUT-039). */
@SpringBootTest
@Transactional
class LoadoutTakeOverServiceTest {

  @Autowired private LoadoutTakeOverService service;
  @Autowired private LoadoutShareService sharing;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationContext context;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User owner;
  private User recipient;
  private UUID target;
  private UUID source;
  private String code;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Take" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    owner = hangar.user("owner");
    recipient = hangar.user("recipient");
    target = hangar.ship(recipient, parts.type).getId();
    source =
        loadouts
            .create(
                owner.getId(),
                hangar.ship(owner, parts.type).getId(),
                new LoadoutCreateRequest("Escort", "https://www.erkul.games/loadout/abc"))
            .id();
    save(
        0,
        parts.paint,
        new SlotEntryRequest(SHIELD, parts.otherShield, Acquisition.LOOTED, null, null),
        entry(NOSE, null));
    code = sharing.share(owner.getId(), source).code();
  }

  @Test
  void theCopy_hasTheParts_withoutHowTheOwnerGotThem_andOutlivesTheShare() {
    LoadoutDto taken = take("Escort");
    sharing.end(owner.getId(), source);

    LoadoutEquipmentDto copy = equipment.view(recipient.getId(), taken.id());
    assertThat(taken.name()).isEqualTo("Escort");
    assertThat(taken.erkulUrl()).isNull();
    assertThat(copy.paintItemId()).isEqualTo(parts.paint);
    assertThat(copy.entries())
        .extracting(SlotEntryDto::slot, SlotEntryDto::itemId, SlotEntryDto::acquisition)
        .containsExactlyInAnyOrder(
            tuple(NOSE, null, null), tuple(SHIELD, parts.otherShield, Acquisition.UNKNOWN));
    ShipLoadoutsDto view = loadouts.view(recipient.getId(), target);
    assertThat(view.sharing().shares()).isEmpty();
    assertThat(view.active().loadoutId()).isNull();
    assertThat(LoadoutFixtures.of(context).audits(recipient.getId()))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.get("event_type")).isEqualTo("LOADOUT_CREATED");
          assertThat(row.get("details")).isEqualTo("origin=TAKEN_OVER entries=2");
        });
  }

  @Test
  void theWeaponAssignment_comesAlong() {
    equipment.save(
        owner.getId(),
        source,
        new LoadoutEquipmentRequest(
            1L, List.of(), null, List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT))));

    assertThat(equipment.view(recipient.getId(), take("Escort").id()).assignments())
        .containsExactly(new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT));
  }

  @Test
  void aShareChangedAfterOpening_isCopiedAsItIsNow() {
    save(1, null, entry(SHIELD, null));

    LoadoutEquipmentDto copy = equipment.view(recipient.getId(), take("Escort").id());

    assertThat(copy.paintItemId()).isNull();
    assertThat(copy.entries())
        .extracting(SlotEntryDto::slot, SlotEntryDto::itemId)
        .containsExactly(tuple(SHIELD, null));
  }

  @Test
  void aTakenName_getsANumber() {
    take("Escort");

    assertThat(take("escort").name()).isEqualTo("escort (2)");
  }

  @Test
  void aStaleEntryOrPaint_blocksEverything() {
    parts.retire(parts.otherShield);
    entityManager.clear();
    refused(LoadoutTakeOverProblemCode.LOADOUT_SHARE_STALE, target);

    parts.offerAgain(parts.otherShield);
    parts.retire(parts.paint);
    entityManager.clear();
    refused(LoadoutTakeOverProblemCode.LOADOUT_SHARE_STALE, target);
    assertThat(loadouts.view(recipient.getId(), target).loadouts()).isEmpty();
  }

  @Test
  void aShipOfAnotherType_isRefused() {
    ShipType other = LoadoutFixtures.of(context).withPorts(hangar.shipType("Titan", true));
    Ship titan = hangar.ship(recipient, other);

    refused(LoadoutTakeOverProblemCode.LOADOUT_SHARE_OF_OTHER_SHIP_TYPE, titan.getId());
  }

  @Test
  void aShipWithTenLoadouts_isRefused_andListedAsFull() {
    LoadoutFixtures.names(LoadoutService.MAX_PER_SHIP)
        .forEach(name ->
            loadouts.create(recipient.getId(), target, new LoadoutCreateRequest(name, null)));

    assertThatThrownBy(() -> take("Escort"))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal ->
                assertThat(refusal.getProblemCode())
                    .isEqualTo(LoadoutProblemCode.LOADOUT_LIMIT_REACHED));
    assertThat(service.ships(recipient.getId(), parts.type.getId()))
        .singleElement()
        .satisfies(ship -> {
          assertThat(ship.shipId()).isEqualTo(target);
          assertThat(ship.atLimit()).isTrue();
        });
  }

  @Test
  void anothersShip_andAnUnknownCode_areNotFound() {
    UUID foreign = hangar.ship(owner, parts.type).getId();

    assertThatThrownBy(() -> takeOnto(foreign, code, "Escort"))
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Ship not found");
    assertThatThrownBy(() -> takeOnto(target, "R0000000000", "Escort"))
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Share not found");
  }

  @Test
  void aSaveOfTheOwnerWhileItIsRead_refusesTheMixture() {
    Ship ship = entityManager.find(Ship.class, target);
    Loadout read = new Loadout();
    read.setId(source);
    read.setShipId(target);
    SharedLoadoutOpening opening = mock(SharedLoadoutOpening.class);
    when(opening.open(any(), any()))
        .thenReturn(new SharedLoadout(ShareCode.parse(code).orElseThrow(), read, ship));
    LoadoutShips ships = mock(LoadoutShips.class);
    when(ships.lockCarrying(any(), any())).thenReturn(ship);
    LoadoutEquipmentStore store = mock(LoadoutEquipmentStore.class);
    when(store.of(read)).thenReturn(LoadoutEquipment.NONE);
    LoadoutRepository repository = mock(LoadoutRepository.class);
    when(repository.findEquipmentVersion(source))
        .thenReturn(Optional.of(read.getEquipmentVersion() + 1));
    LoadoutTakeOverService racing =
        new LoadoutTakeOverService(
            opening,
            ships,
            repository,
            store,
            mock(LoadoutItemHold.class),
            mock(ShipLoadoutReader.class),
            loadouts);

    assertThatThrownBy(() ->
            racing.takeOver(recipient.getId(), new LoadoutTakeOverRequest(code, target, "Escort")))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  private void refused(@NotNull LoadoutTakeOverProblemCode expected, @NotNull UUID ship) {
    assertThatThrownBy(() -> takeOnto(ship, code, "Escort"))
        .isInstanceOfSatisfying(
            LoadoutTakeOverRefusedException.class,
            refusal -> assertThat(refusal.getProblemCode()).isEqualTo(expected));
  }

  private @NotNull LoadoutDto take(@NotNull String name) {
    return takeOnto(target, code, name);
  }

  private @NotNull LoadoutDto takeOnto(
      @NotNull UUID ship, @NotNull String typed, @NotNull String name) {
    return service.takeOver(recipient.getId(), new LoadoutTakeOverRequest(typed, ship, name));
  }

  private void save(long seen, @Nullable UUID paint, SlotEntryRequest... entries) {
    equipment.save(
        owner.getId(),
        source,
        new LoadoutEquipmentRequest(seen, List.of(entries), paint, List.of()));
  }
}
