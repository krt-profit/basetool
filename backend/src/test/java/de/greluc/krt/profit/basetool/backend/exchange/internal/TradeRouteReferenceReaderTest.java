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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRefDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogueReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.travel.api.AvoidedConnection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

/** References of a trade-route request by {@code bt}, UEX id and star-system pair. */
class TradeRouteReferenceReaderTest {

  private static final UUID TERMINAL = new UUID(1, 1);
  private static final UUID STANTON = new UUID(1, 2);
  private static final UUID PYRO = new UUID(1, 3);

  private final CatalogueTradeReferenceReader references =
      mock(CatalogueTradeReferenceReader.class);
  private final TradeRouteCatalogueReader catalogues =
      mock(TradeRouteCatalogueReader.class, Answers.RETURNS_DEEP_STUBS);
  private final TradeRouteReferenceReader reader =
      new TradeRouteReferenceReader(references, catalogues);

  @Test
  void aReferenceResolvesByEitherId() {
    when(references.idsByUexId(CatalogueTradeKind.TERMINAL, Set.of(89)))
        .thenReturn(Map.of(89, TERMINAL));

    List<UUID> ids =
        reader
            .resolve(known ->
                List.of(
                    known.idOf(
                        CatalogueTradeKind.TERMINAL, "/a", new ExchangeTradeRefDto(null, 89)),
                    known.idOf(CatalogueTradeKind.STAR_SYSTEM, "/b", ExchangeTradeRefDto.of(PYRO))))
            .value();

    assertThat(ids).containsExactly(TERMINAL, PYRO);
  }

  @Test
  void aRequestOfOwnIdsReadsNoTable() {
    reader.resolve(
        known -> known.idOf(CatalogueTradeKind.TERMINAL, "/a", ExchangeTradeRefDto.of(TERMINAL)));

    verify(references, never()).idsByUexId(any(), anySet());
  }

  @Test
  void theFirstUnknownUexIdIsNamed() {
    assertRefused(
        () ->
            reader.resolve(known ->
                List.of(
                    known.idOf(CatalogueTradeKind.TERMINAL, "/a", ExchangeTradeRefDto.of(TERMINAL)),
                    known.idOf(CatalogueTradeKind.TERMINAL, "/b", new ExchangeTradeRefDto(null, 1)),
                    known.idOf(
                        CatalogueTradeKind.TERMINAL, "/c", new ExchangeTradeRefDto(null, 2)))),
        "/b");
  }

  @Test
  void anIdTheRouteToolDoesNotKnowIsNamedWhereTheClientWroteIt() {
    TradeRouteReferenceReader.Resolved<UUID> resolved =
        reader.resolve(known ->
            known.idOf(
                CatalogueTradeKind.TERMINAL, "/startTerminal", ExchangeTradeRefDto.of(TERMINAL)));

    assertRefused(
        () ->
            resolved.calling(() -> {
              throw TradeRouteProblemException.unknownReference(
                  "key", "/startTerminalId", TERMINAL);
            }),
        "/startTerminal");
  }

  @Test
  void aConnectionIsNamedByItsTwoSystemsInAnyOrder() {
    JumpGateway first = gateway(new UUID(2, 1), STANTON);
    JumpGateway second = gateway(new UUID(2, 2), PYRO);
    TradeRouteCatalogue.Connection connection = mock(TradeRouteCatalogue.Connection.class);
    when(connection.ends()).thenReturn(new JumpConnection(first, second));
    when(catalogues.current().connections()).thenReturn(List.of(connection));
    AvoidedConnection expected = new AvoidedConnection(new UUID(2, 1), new UUID(2, 2));

    assertThat(reader.resolve(known -> known.connections("/x", PYRO, STANTON)).value())
        .containsExactly(expected);
    assertThat(reader.resolve(known -> known.connections("/x", STANTON, PYRO)).value())
        .containsExactly(expected);
    assertRefused(() -> reader.resolve(known -> known.connections("/x", STANTON, STANTON)), "/x");
  }

  private static JumpGateway gateway(UUID orbit, UUID system) {
    JumpGateway gateway = mock(JumpGateway.class);
    when(gateway.orbitId()).thenReturn(orbit);
    when(gateway.starSystemId()).thenReturn(system);
    return gateway;
  }

  private static void assertRefused(Runnable call, String pointer) {
    assertThatThrownBy(call::run)
        .isInstanceOfSatisfying(
            ExchangeProblemException.class,
            problem -> {
              assertThat(problem.code()).isEqualTo("TRADE_ROUTE_UNKNOWN_REFERENCE");
              assertThat(problem.extraProperties()).isEqualTo(Map.of("pointer", pointer));
            });
  }
}
