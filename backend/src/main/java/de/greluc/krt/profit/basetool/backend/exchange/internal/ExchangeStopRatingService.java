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
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingReportsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingReportsDto.ExchangeStopRatingReportDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingWriteDto.ExchangeStopRatingDeletedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingWriteDto.ExchangeStopRatingNewDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingsDto.ExchangeRatedOfferDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingsDto.ExchangeRatedPlaceDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingsDto.ExchangeRatedTerminalDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeNamedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradePlaceDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberStopRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.OwnStopRating;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingAggregates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogueReader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serves the stop ratings to an exchange client: the aggregates of all members, which name nobody,
 * and the acting member's own reports (REQ-TXCH-017).
 */
@Service
@RequiredArgsConstructor
public class ExchangeStopRatingService {

  private static final String TERMINAL = "/terminal";
  private static final String COMMODITY = "/commodity";

  private final MemberStopRatings ratings;
  private final TradeRouteCatalogueReader catalogues;
  private final TradeRouteReferenceReader references;
  private final TradeRouteNameReader names;

  /**
   * Shows what the members' reports add up to.
   *
   * @return the aggregates per place and terminal
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeStopRatingsDto aggregates() {
    StopRatingAggregates found = ratings.aggregates();
    return names.named(known ->
        new ExchangeStopRatingsDto(
            found.dataVersion(),
            of(found, RatingScale.DANGER).flatMap(rating -> place(rating, known)).toList(),
            terminals(found, known)));
  }

  /**
   * Lists the member's own reports.
   *
   * @param caller the acting member and client
   * @return the counting reports, the newest first
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeStopRatingReportsDto own(@NotNull ExchangeCaller caller) {
    List<OwnStopRating> own = ratings.own(caller.member());
    return names.named(known ->
        new ExchangeStopRatingReportsDto(
            own.stream().map(report -> shown(report, known)).toList()));
  }

  /**
   * Stores a report of the member with the client as its origin.
   *
   * @param caller the acting member and client
   * @param body what the member observed
   * @return the stored report
   * @throws ExchangeProblemException when the terminal, its place or the commodity is unknown
   */
  @NotNull
  @Transactional
  public ExchangeStopRatingReportDto report(
      @NotNull ExchangeCaller caller, @NotNull ExchangeStopRatingNewDto body) {
    TradeRouteReferenceReader.Resolved<StopRatingRequest> asked =
        references.resolve(known -> new StopRatingRequest(object(body, known), body.value()));
    RatingObject object = placed(asked.value().object());
    OwnStopRating stored =
        asked.calling(() ->
            ratings.report(
                caller.member(), caller.clientId(), new StopRatingRequest(object, body.value())));
    return names.named(known -> shown(stored, known));
  }

  /**
   * Deletes one of the member's reports.
   *
   * @param caller the acting member and client
   * @param reportId the report
   * @return the id it had
   */
  @NotNull
  @Transactional
  public ExchangeStopRatingDeletedDto delete(
      @NotNull ExchangeCaller caller, @NotNull UUID reportId) {
    ratings.delete(caller.member(), reportId);
    return new ExchangeStopRatingDeletedDto(reportId);
  }

  /** Maps the rated object; danger keeps the terminal until its place is known. */
  @NotNull
  private static RatingObject object(
      @NotNull ExchangeStopRatingNewDto body, @NotNull TradeRouteReferences known) {
    return new RatingObject(
        body.scale(),
        null,
        known.idOf(CatalogueTradeKind.TERMINAL, TERMINAL, body.terminal()),
        body.commodity() == null
            ? null
            : known.idOf(CatalogueTradeKind.COMMODITY, COMMODITY, body.commodity()),
        body.side());
  }

  /** Turns the danger of a terminal into the danger of the place it stands at. */
  @NotNull
  private RatingObject placed(@NotNull RatingObject object) {
    if (object.scale() != RatingScale.DANGER) {
      return object;
    }
    return catalogues.current().terminals().stream()
        .filter(terminal -> terminal.id().equals(object.terminalId()))
        .findFirst()
        .flatMap(terminal -> Optional.ofNullable(terminal.placeId()))
        .map(RatingObject::danger)
        .orElseThrow(() -> ExchangeProblemException.tradeRouteUnknownReference(TERMINAL));
  }

  @NotNull
  private static Stream<RatingAggregate> of(
      @NotNull StopRatingAggregates found, @NotNull RatingScale scale) {
    return found.ratings().stream().filter(rating -> rating.object().scale() == scale);
  }

  /** Shows a rated place; one that nothing names any more is left out. */
  @NotNull
  private static Stream<ExchangeRatedPlaceDto> place(
      @NotNull RatingAggregate rating, @NotNull TradeRouteNames known) {
    ExchangeTradePlaceDto place = known.place(Objects.requireNonNull(rating.object().placeId()));
    return place == null
        ? Stream.empty()
        : Stream.of(new ExchangeRatedPlaceDto(place, TradeRouteMapper.rating(rating)));
  }

  /** Groups bugs and availability by terminal; a terminal or commodity that is gone is left out. */
  @NotNull
  private static List<ExchangeRatedTerminalDto> terminals(
      @NotNull StopRatingAggregates found, @NotNull TradeRouteNames known) {
    Map<UUID, RatingAggregate> bugs =
        of(found, RatingScale.BUGS)
            .collect(Collectors.toMap(ExchangeStopRatingService::terminalOf, rating -> rating));
    Map<UUID, List<RatingAggregate>> offers =
        of(found, RatingScale.AVAILABILITY)
            .collect(
                Collectors.groupingBy(
                    ExchangeStopRatingService::terminalOf,
                    LinkedHashMap::new,
                    Collectors.toList()));
    return Stream.concat(bugs.keySet().stream(), offers.keySet().stream())
        .distinct()
        .sorted()
        .flatMap(id -> {
          List<ExchangeRatedOfferDto> rated =
              offers.getOrDefault(id, List.of()).stream()
                  .flatMap(rating -> offer(rating, known))
                  .toList();
          ExchangeTradeNamedDto terminal = known.terminal(id);
          return terminal == null
              ? Stream.empty()
              : Stream.of(
                  new ExchangeRatedTerminalDto(
                      terminal, TradeRouteMapper.ratingOrNull(bugs.get(id)), rated));
        })
        .toList();
  }

  @NotNull
  private static Stream<ExchangeRatedOfferDto> offer(
      @NotNull RatingAggregate rating, @NotNull TradeRouteNames known) {
    RatingObject object = rating.object();
    ExchangeTradeNamedDto commodity = known.commodity(Objects.requireNonNull(object.commodityId()));
    return commodity == null
        ? Stream.empty()
        : Stream.of(
            new ExchangeRatedOfferDto(
                commodity, Objects.requireNonNull(object.side()), TradeRouteMapper.rating(rating)));
  }

  @NotNull
  private static UUID terminalOf(@NotNull RatingAggregate rating) {
    return Objects.requireNonNull(rating.object().terminalId());
  }

  @NotNull
  private static ExchangeStopRatingReportDto shown(
      @NotNull OwnStopRating report, @NotNull TradeRouteNames known) {
    RatingObject object = report.object();
    return new ExchangeStopRatingReportDto(
        report.id(),
        object.scale(),
        object.placeId() == null ? null : known.place(object.placeId()),
        named(object.terminalId(), known::terminal),
        named(object.commodityId(), known::commodity),
        object.side(),
        report.value(),
        report.reportedAt(),
        report.weightPercent(),
        report.countsUntil());
  }

  @Nullable
  private static ExchangeTradeNamedDto named(@Nullable UUID id, @NotNull Naming naming) {
    return id == null ? null : naming.of(id);
  }

  /** Names a row. */
  @FunctionalInterface
  private interface Naming {

    /**
     * Names a row by its id.
     *
     * @param id the id
     * @return the name, or {@code null} when the row is gone
     */
    @Nullable
    ExchangeTradeNamedDto of(@NotNull UUID id);
  }
}
