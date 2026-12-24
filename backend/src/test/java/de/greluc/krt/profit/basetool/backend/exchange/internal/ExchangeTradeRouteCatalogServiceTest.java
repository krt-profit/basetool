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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeDrive;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradePlace;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeTerminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CommodityWarning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogueReader;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The trade-route catalogue document and its data version (REQ-TXCH-007). */
class ExchangeTradeRouteCatalogServiceTest {

  private static final UUID STANTON = new UUID(1, 1);
  private static final UUID PYRO = new UUID(1, 2);
  private static final UUID ORBIT_A = new UUID(2, 1);
  private static final UUID ORBIT_B = new UUID(2, 2);
  private static final UUID TERMINAL = new UUID(3, 1);
  private static final UUID GONE = new UUID(3, 2);
  private static final UUID CATEGORY = new UUID(4, 1);
  private static final UUID COMMODITY = new UUID(5, 1);
  private static final UUID SHIP = new UUID(6, 1);
  private static final UUID DRIVE = new UUID(7, 1);

  private final TradeRouteCatalogueReader catalogues = mock(TradeRouteCatalogueReader.class);
  private final CatalogueTradeReferenceReader references =
      mock(CatalogueTradeReferenceReader.class);
  private final ExchangeTradeRouteCatalogService service =
      new ExchangeTradeRouteCatalogService(
          catalogues,
          references,
          new TradeRoutePlaces(references, mock(CatalogueDisplayNameReader.class)));

  @BeforeEach
  void setUp() {
    when(catalogues.current()).thenReturn(catalogue("v1"));
    names(CatalogueTradeKind.STAR_SYSTEM, Map.of(STANTON, name(68, "Stanton", null)));
    names(CatalogueTradeKind.CATEGORY, Map.of(CATEGORY, name(null, "Metal", null)));
    names(CatalogueTradeKind.COMMODITY, Map.of(COMMODITY, name(41, "Iron", CATEGORY)));
    names(CatalogueTradeKind.SHIP_TYPE, Map.of(SHIP, name(18, "Hauler", null)));
    when(references.gateways(anySet()))
        .thenReturn(
            Map.of(
                ORBIT_A, gateway("Pyro Gateway", 70),
                ORBIT_B, gateway("Stanton Gateway", 71)));
    when(references.terminals(any()))
        .thenReturn(
            Map.of(
                TERMINAL,
                new CatalogueTradeTerminal(
                    89, "Admin", new CatalogueTradePlace("Port", null, 12))));
    when(references.drives(Set.of(DRIVE)))
        .thenReturn(
            Map.of(
                DRIVE,
                new CatalogueTradeDrive(1421, "Voyage", 2, ShipComponentClass.CIVILIAN, "A")));
  }

  @Test
  void everyRowCarriesItsBasetoolAndUexIdAndMatchesThePublishedSchema() {
    ExchangeTradeRouteCatalogDto catalog = service.catalog();

    assertThat(catalog.terminals())
        .singleElement()
        .satisfies(terminal -> {
          assertThat(terminal.bt()).isEqualTo(TERMINAL);
          assertThat(terminal.uexId()).isEqualTo(89);
          assertThat(terminal.place().name()).isEqualTo("Port");
          assertThat(terminal.loadingModes())
              .containsExactly(LoadingMode.AUTO_LOAD, LoadingMode.LOADING_DOCK);
        });
    assertThat(catalog.jumpConnections())
        .singleElement()
        .satisfies(connection -> {
          assertThat(connection.largestShipSize()).isEqualTo(JumpTunnelSize.L);
          assertThat(connection.ends())
              .extracting(end -> end.gateway().name())
              .containsExactly("Pyro Gateway", "Stanton Gateway");
        });
    assertThat(catalog.commodities().getFirst().categoryBt()).isEqualTo(CATEGORY);
    assertThat(catalog.shipTypes().getFirst().defaultDriveBt()).isEqualTo(DRIVE);
    assertThat(catalog.quantumDrives().getFirst().uexId()).isEqualTo(1421);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-catalog.schema.json",
        JsonMapper.builder().build().writeValueAsString(catalog),
        "the catalogue");
  }

  @Test
  void oneDataVersionIsAlwaysOneDocument() {
    ExchangeTradeRouteCatalogDto first = service.catalog();
    names(CatalogueTradeKind.COMMODITY, Map.of(COMMODITY, name(41, "Renamed", CATEGORY)));

    assertThat(service.catalog()).isEqualTo(first);

    when(catalogues.current()).thenReturn(catalogue("v2"));

    assertThat(service.catalog().dataVersion()).isEqualTo("v2");
    assertThat(service.catalog().commodities().getFirst().name()).isEqualTo("Renamed");
  }

  private void names(CatalogueTradeKind kind, Map<UUID, CatalogueTradeName> rows) {
    when(references.names(eq(kind), anySet())).thenReturn(rows);
  }

  private static CatalogueTradeName name(Integer uexId, String name, UUID category) {
    return new CatalogueTradeName(uexId, name, category);
  }

  private static CatalogueTradeGateway gateway(String name, int station) {
    return new CatalogueTradeGateway(new CatalogueTradePlace(name, null, station), null);
  }

  private static TradeRouteCatalogue catalogue(String version) {
    return new TradeRouteCatalogue(
        version,
        Set.of(STANTON),
        List.of(
            new TradeRouteCatalogue.Connection(
                new JumpConnection(
                    new JumpGateway(ORBIT_A, "A", STANTON, "Stanton"),
                    new JumpGateway(ORBIT_B, "B", PYRO, "Pyro")),
                JumpTunnelSize.L)),
        List.of(terminal(TERMINAL), terminal(GONE)),
        Set.of(CATEGORY),
        List.of(
            new TradeRouteCatalogue.Commodity(
                COMMODITY, false, Set.of(CommodityWarning.EXPLOSIVE))),
        List.of(new TradeRouteCatalogue.OfferedShipType(SHIP, 120, DRIVE)),
        Set.of(DRIVE));
  }

  private static TradeRouteCatalogue.Terminal terminal(UUID id) {
    return new TradeRouteCatalogue.Terminal(
        id,
        STANTON,
        null,
        LocationKind.SPACE_STATION,
        Set.of(LoadingMode.LOADING_DOCK, LoadingMode.AUTO_LOAD),
        32,
        true,
        null,
        true);
  }
}
