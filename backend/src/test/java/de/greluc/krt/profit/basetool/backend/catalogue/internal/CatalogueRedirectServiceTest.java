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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectPair;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Verifies that each redirect kind is read from its own redirect table (REQ-CATX-008). */
@ExtendWith(MockitoExtension.class)
class CatalogueRedirectServiceTest {

  @Mock private GameItemRedirectRepository items;
  @Mock private ManufacturerRedirectRepository manufacturers;
  @Mock private ShipTypeRedirectRepository shipTypes;
  @Mock private MaterialRedirectRepository materials;
  @Mock private StarmapObjectRedirectRepository starmapObjects;
  @InjectMocks private CatalogueRedirectService service;

  private static final CatalogueRedirectPair PAIR =
      new CatalogueRedirectPair(UUID.randomUUID(), UUID.randomUUID());

  /** The manufacturer kind reads only the manufacturer aliases. */
  @Test
  void manufacturerRedirectsComeFromTheManufacturerAliases() {
    when(manufacturers.findPairs()).thenReturn(List.of(PAIR));

    assertThat(service.redirects(CatalogueRedirectKind.MANUFACTURER)).containsExactly(PAIR);
    verifyNoInteractions(items, shipTypes, materials, starmapObjects);
  }

  /** The item kind reads the game item aliases the item merge already keeps. */
  @Test
  void itemRedirectsComeFromTheGameItemAliases() {
    when(items.findPairs()).thenReturn(List.of(PAIR));

    assertThat(service.redirects(CatalogueRedirectKind.ITEM)).containsExactly(PAIR);
    verifyNoInteractions(manufacturers, shipTypes, materials, starmapObjects);
  }

  /** The ship type kind reads the ship type aliases. */
  @Test
  void shipTypeRedirectsComeFromTheShipTypeAliases() {
    when(shipTypes.findPairs()).thenReturn(List.of(PAIR));

    assertThat(service.redirects(CatalogueRedirectKind.SHIP_TYPE)).containsExactly(PAIR);
    verifyNoInteractions(items, manufacturers, materials, starmapObjects);
  }

  /** The material kind reads the material aliases. */
  @Test
  void materialRedirectsComeFromTheMaterialAliases() {
    when(materials.findPairs()).thenReturn(List.of(PAIR));

    assertThat(service.redirects(CatalogueRedirectKind.MATERIAL)).containsExactly(PAIR);
    verifyNoInteractions(items, manufacturers, shipTypes, starmapObjects);
  }

  /** The starmap kind reads the former ids of the objects that carry a storage place. */
  @Test
  void starmapRedirectsComeFromTheStarmapObjectAliases() {
    when(starmapObjects.findPairs()).thenReturn(List.of(PAIR));

    assertThat(service.redirects(CatalogueRedirectKind.STARMAP_OBJECT)).containsExactly(PAIR);
    verifyNoInteractions(items, manufacturers, shipTypes, materials);
  }
}
