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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.choice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The complete outfits behind a member's route choices (REQ-TRADE-017). */
class HangarOutfitsTest {

  private static final LoadoutChoice ACTIVE = new LoadoutChoice.Active();
  private static final LoadoutChoice DEFAULT = new LoadoutChoice.Default();
  private static final ShipOutfit FACTORY =
      new ShipOutfit(null, false, new ShipDrive.Unknown(), new OutfitCargo.AsType(), List.of());

  private final ShipOutfitReader reader = mock(ShipOutfitReader.class);
  private final HangarOutfits outfits = new HangarOutfits(reader);
  private final UUID ship = UUID.randomUUID();
  private final StoredLoadout modules = new StoredLoadout(UUID.randomUUID(), ship, "Modules");
  private final LoadoutChoice stored = new LoadoutChoice.Stored(modules.id());

  @Test
  void changingTheActiveLoadoutKeepsEveryFieldOfEachChoice() {
    ShipOutfit fitted =
        new ShipOutfit(
            modules.id(),
            false,
            TestDrives.known(TestDrives.TS_2),
            new OutfitCargo.Amount(74, List.of(1.0, 8.0)),
            List.of(new StandInPart("bay", LoadoutSlotKind.MODULE, StandInReason.PART_RETIRED)),
            List.of(new FreightGrid(74, List.of(1.0, 8.0))));
    when(reader.read(Map.of(ship, ACTIVE)))
        .thenReturn(Map.of(ship, fitted))
        .thenReturn(Map.of(ship, FACTORY));
    when(reader.read(Map.of(ship, DEFAULT))).thenReturn(Map.of(ship, FACTORY));
    when(reader.read(Map.of(ship, stored))).thenReturn(Map.of(ship, fitted));

    assertThat(outfits.read(List.of(ship), List.of(modules)))
        .isEqualTo(Map.of(ship, Map.of(ACTIVE, fitted, DEFAULT, FACTORY, stored, fitted)));
    assertThat(outfits.read(List.of(ship), List.of(modules)))
        .isEqualTo(Map.of(ship, Map.of(ACTIVE, FACTORY, DEFAULT, FACTORY, stored, fitted)));
    verify(reader).read(Map.of(ship, DEFAULT));
    verify(reader).read(Map.of(ship, stored));
  }

  @Test
  void aMissingLoadoutKeepsTheFallbackUnderItsRequestedId() {
    ShipOutfit fallback = new ShipOutfit(null, true, FACTORY.drive(), FACTORY.cargo(), List.of());
    when(reader.read(Map.of(ship, ACTIVE))).thenReturn(Map.of(ship, FACTORY));
    when(reader.read(Map.of(ship, stored))).thenReturn(Map.of(ship, fallback));

    assertThat(outfits.read(List.of(ship), List.of(modules)))
        .isEqualTo(Map.of(ship, Map.of(ACTIVE, FACTORY, DEFAULT, FACTORY, stored, fallback)));
  }

  @Test
  void aShipLostDuringAReadLeavesNoPartialChoiceOrFurtherRequests() {
    StoredLoadout later = new StoredLoadout(UUID.randomUUID(), ship, "Later");
    StoredLoadout other = new StoredLoadout(UUID.randomUUID(), UUID.randomUUID(), "Other");
    when(reader.read(Map.of(ship, ACTIVE))).thenReturn(Map.of(ship, FACTORY));
    when(reader.read(Map.of(ship, stored))).thenReturn(Map.of());

    assertThat(outfits.read(List.of(ship), List.of(modules, later, other))).isEmpty();
    verify(reader).read(Map.of(ship, ACTIVE));
    verify(reader).read(Map.of(ship, stored));
    verifyNoMoreInteractions(reader);
  }
}
