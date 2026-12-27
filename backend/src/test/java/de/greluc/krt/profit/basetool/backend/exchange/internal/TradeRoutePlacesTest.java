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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradePlace;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeTerminal;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLocationDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradePlaceDto;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The leaves a trade place carries (REQ-TXCH-006). */
class TradeRoutePlacesTest {

  private static final UUID OBJECT = new UUID(1, 1);
  private static final UUID GUID = new UUID(2, 2);

  private final CatalogueTradeReferenceReader references =
      mock(CatalogueTradeReferenceReader.class);
  private final CatalogueDisplayNameReader displayNames = mock(CatalogueDisplayNameReader.class);
  private final TradeRoutePlaces places = new TradeRoutePlaces(references, displayNames);

  @BeforeEach
  void setUp() {
    when(references.starmapGuids(Set.of(OBJECT))).thenReturn(Map.of(OBJECT, GUID));
    when(displayNames.starmapNames(Set.of(GUID))).thenReturn(Map.of(GUID, "Area18"));
  }

  @Test
  void aLinkedPlaceCarriesItsUexLinkItsGuidAndItsStarmapName() {
    assertThat(named(new CatalogueTradePlace("Area 18", 4, null), OBJECT))
        .isEqualTo(
            new ExchangeTradePlaceDto(
                "Area 18", new ExchangeLocationDto.UexRef("CITY", 4), GUID, "Area18"));
  }

  @Test
  void anUnlinkedPlaceHasNoStarmapName() {
    assertThat(named(new CatalogueTradePlace("HDMS-Edmond", null, null), null))
        .isEqualTo(new ExchangeTradePlaceDto("HDMS-Edmond", null, null, null));
  }

  @Test
  void aPlaceUexDoesNotKnowIsNamedAfterItsStarmapObject() {
    assertThat(named(null, OBJECT))
        .isEqualTo(new ExchangeTradePlaceDto("Area18", null, GUID, "Area18"));
  }

  @Test
  void aPlaceWithoutAnyNameIsLeftOut() {
    assertThat(places.of(Map.of("key", new TradeRoutePlaces.Site(null, null)))).isEmpty();
  }

  @Test
  void aTerminalStandsAtItsPlace() {
    UUID terminal = new UUID(3, 3);
    UUID unlinked = new UUID(4, 4);
    Map<UUID, UUID> objects = new HashMap<>();
    objects.put(terminal, OBJECT);
    objects.put(unlinked, null);

    assertThat(
            places.ofTerminals(
                objects,
                Map.of(
                    terminal,
                    new CatalogueTradeTerminal(
                        7, "Kiosk", new CatalogueTradePlace("Port", null, 9)))))
        .containsExactly(
            Map.entry(
                terminal,
                new ExchangeTradePlaceDto(
                    "Port", new ExchangeLocationDto.UexRef("SPACE_STATION", 9), GUID, "Area18")));
  }

  private ExchangeTradePlaceDto named(CatalogueTradePlace place, UUID object) {
    return places.of(Map.of("key", new TradeRoutePlaces.Site(place, object))).get("key");
  }
}
