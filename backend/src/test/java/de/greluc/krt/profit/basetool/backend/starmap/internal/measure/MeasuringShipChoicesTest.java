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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasuringDrivesDto.OfferedDrive;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasuringShipsDto.OfferedType;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasuringShipsDto.OwnShip;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveChoices;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShips;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** What a member can choose to measure with (REQ-MAP-004). */
@ExtendWith(MockitoExtension.class)
class MeasuringShipChoicesTest {

  private static final UUID MEMBER = UUID.randomUUID();

  @Mock private ShipTypeRepository shipTypes;
  @Mock private GameItemRepository gameItems;
  @Mock private QuantumDriveCatalogue quantumDrives;
  @Mock private ShipDrives shipDrives;
  @Mock private MemberShips memberShips;
  @Mock private AuthHelperService authHelper;
  @InjectMocks private MeasuringShipChoices choices;

  @Test
  @DisplayName("types without cargo space are offered, withdrawn ones only as own ships")
  void theShipsAreListed() {
    ShipType fighter = type("Gladius", false);
    fighter.setScu(BigDecimal.ZERO);
    ShipType cargo = type("avenger", false);
    ShipType withdrawn = type("Old", true);
    MemberShip unnamed = new MemberShip(UUID.randomUUID(), withdrawn.getId(), null);
    MemberShip named = new MemberShip(UUID.randomUUID(), fighter.getId(), "Alpha");
    MemberShip groundVehicle = new MemberShip(UUID.randomUUID(), UUID.randomUUID(), "Rover");
    when(quantumDrives.capableShipTypes())
        .thenReturn(Set.of(fighter.getId(), cargo.getId(), withdrawn.getId()));
    when(shipTypes.findAllById(any())).thenReturn(List.of(fighter, cargo, withdrawn));
    when(authHelper.currentUserId()).thenReturn(Optional.of(MEMBER));
    when(memberShips.shipsOf(MEMBER)).thenReturn(List.of(unnamed, groundVehicle, named));

    MeasuringShipsDto ships = choices.ships();

    assertThat(ships.types())
        .containsExactly(
            new OfferedType(cargo.getId(), "avenger", null),
            new OfferedType(fighter.getId(), "Gladius", null));
    assertThat(ships.own())
        .containsExactly(
            new OwnShip(named.id(), fighter.getId(), "Alpha", "Gladius", null),
            new OwnShip(unnamed.id(), withdrawn.getId(), null, "Old", null));
  }

  @Test
  @DisplayName("the drives stand by size and name, and the factory's is marked")
  void theDrivesAreListed() {
    UUID shipType = UUID.randomUUID();
    GameItem large = drive("Alpha", 2);
    GameItem unsized = drive("Aaa", null);
    GameItem beacon = drive("Beacon", 1);
    GameItem atlas = drive("Atlas", 1);
    List<GameItem> items = List.of(large, unsized, beacon, atlas);
    List<UUID> ids = items.stream().map(GameItem::getId).toList();
    when(shipDrives.choicesFor(shipType)).thenReturn(new DriveChoices(true, beacon.getId(), ids));
    when(gameItems.findAllById(ids)).thenReturn(items);

    assertThat(choices.drives(shipType))
        .isEqualTo(
            new MeasuringDrivesDto(
                true,
                List.of(
                    new OfferedDrive(atlas.getId(), "Atlas", null, 1, false),
                    new OfferedDrive(beacon.getId(), "Beacon", null, 1, true),
                    new OfferedDrive(large.getId(), "Alpha", null, 2, false),
                    new OfferedDrive(unsized.getId(), "Aaa", null, null, false))));
  }

  private static ShipType type(String name, boolean hidden) {
    ShipType type = new ShipType();
    type.setId(UUID.randomUUID());
    type.setName(name);
    type.setP4kUuid(UUID.randomUUID());
    type.setHidden(hidden);
    return type;
  }

  private static GameItem drive(String name, @Nullable Integer size) {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    item.setName(name);
    item.setSizeClass(size);
    return item;
  }
}
