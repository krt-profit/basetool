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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRefDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogueReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.UnknownRouteReference;
import de.greluc.krt.profit.basetool.backend.travel.api.AvoidedConnection;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Resolves the references of a trade-route request by Basetool id or UEX id (REQ-TXCH-004). A name
 * is never resolved.
 */
@Component
@RequiredArgsConstructor
class TradeRouteReferenceReader {

  private final CatalogueTradeReferenceReader references;
  private final TradeRouteCatalogueReader catalogues;

  /**
   * Maps a request, its UEX ids read at once.
   *
   * @param mapping the mapping; it runs twice, first to collect the references
   * @param <T> what it maps to
   * @return the mapped request
   * @throws ExchangeProblemException when a UEX id or a pair of star systems names nothing
   */
  @NotNull
  <T> Resolved<T> resolve(@NotNull Function<TradeRouteReferences, T> mapping) {
    Collected collected = new Collected();
    T _ = mapping.apply(collected);
    Map<CatalogueTradeKind, Map<Integer, UUID>> ids = new EnumMap<>(CatalogueTradeKind.class);
    collected.uexIds.forEach((kind, uexIds) -> ids.put(kind, references.idsByUexId(kind, uexIds)));
    Known known = new Known(ids, catalogues);
    return new Resolved<>(mapping.apply(known), known.pointers);
  }

  /**
   * A mapped request.
   *
   * @param value the request
   * @param pointers where the client's request names each id, in its order
   * @param <T> the type of the request
   */
  record Resolved<T>(@NotNull T value, @NotNull Map<UUID, List<String>> pointers) {

    /**
     * Calls the route tool and turns its unknown reference into the client's own pointer.
     *
     * @param call the call
     * @param <R> what it answers
     * @return the answer
     */
    <R> R calling(@NotNull Supplier<R> call) {
      try {
        return call.get();
      } catch (TradeRouteProblemException e) {
        UnknownRouteReference unknown = e.getUnknownReference();
        if (unknown == null) {
          throw e;
        }
        throw ExchangeProblemException.tradeRouteUnknownReference(pointerTo(unknown));
      }
    }

    /** Finds the place the route tool means, which the client's body may hold one level deeper. */
    @NotNull
    private String pointerTo(@NotNull UnknownRouteReference unknown) {
      List<String> named = pointers.getOrDefault(unknown.id(), List.of(unknown.pointer()));
      return named.stream()
          .filter(pointer -> pointer.endsWith(unknown.pointer()))
          .findFirst()
          .orElseGet(named::getFirst);
    }
  }

  /** Collects the UEX ids and answers with ids nobody keeps. */
  private static final class Collected implements TradeRouteReferences {

    private final Map<CatalogueTradeKind, Set<Integer>> uexIds =
        new EnumMap<>(CatalogueTradeKind.class);

    @NotNull
    @Override
    public UUID idOf(
        @NotNull CatalogueTradeKind kind,
        @NotNull String pointer,
        @NotNull ExchangeTradeRefDto reference) {
      if (reference.bt() != null) {
        return reference.bt();
      }
      Integer uexId = Objects.requireNonNull(reference.uexId());
      uexIds.computeIfAbsent(kind, _ -> new HashSet<>()).add(uexId);
      return new UUID(0, uexId);
    }

    @NotNull
    @Override
    public UUID ownId(@NotNull String pointer, @NotNull UUID id) {
      return id;
    }

    @NotNull
    @Override
    public Set<AvoidedConnection> connections(
        @NotNull String pointer, @NotNull UUID system, @NotNull UUID otherSystem) {
      return Set.of();
    }
  }

  /** Answers with the rows' ids and notes where each is named. */
  @RequiredArgsConstructor
  private static final class Known implements TradeRouteReferences {

    private final Map<CatalogueTradeKind, Map<Integer, UUID>> ids;
    private final TradeRouteCatalogueReader catalogues;
    private final Map<UUID, List<String>> pointers = new HashMap<>();

    @NotNull
    @Override
    public UUID idOf(
        @NotNull CatalogueTradeKind kind,
        @NotNull String pointer,
        @NotNull ExchangeTradeRefDto reference) {
      UUID id =
          reference.bt() != null
              ? reference.bt()
              : ids.getOrDefault(kind, Map.of()).get(reference.uexId());
      if (id == null) {
        throw ExchangeProblemException.tradeRouteUnknownReference(pointer);
      }
      return ownId(pointer, id);
    }

    @NotNull
    @Override
    public UUID ownId(@NotNull String pointer, @NotNull UUID id) {
      pointers.computeIfAbsent(id, _ -> new ArrayList<>()).add(pointer);
      return id;
    }

    @NotNull
    @Override
    public Set<AvoidedConnection> connections(
        @NotNull String pointer, @NotNull UUID system, @NotNull UUID otherSystem) {
      Set<AvoidedConnection> found =
          catalogues.current().connections().stream()
              .map(TradeRouteCatalogue.Connection::ends)
              .filter(ends -> joins(ends, system, otherSystem))
              .map(ends -> new AvoidedConnection(ends.first().orbitId(), ends.second().orbitId()))
              .collect(Collectors.toUnmodifiableSet());
      if (found.isEmpty()) {
        throw ExchangeProblemException.tradeRouteUnknownReference(pointer);
      }
      return found;
    }

    private static boolean joins(
        @NotNull JumpConnection ends, @NotNull UUID system, @NotNull UUID otherSystem) {
      UUID first = ends.first().starSystemId();
      UUID second = ends.second().starSystemId();
      return (first.equals(system) && second.equals(otherSystem))
          || (first.equals(otherSystem) && second.equals(system));
    }
  }
}
