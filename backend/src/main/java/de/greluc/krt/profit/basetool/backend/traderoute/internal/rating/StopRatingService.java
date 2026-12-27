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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LatestPatchChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.OwnStopRating;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingAggregates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Takes the members' reports about stops and shows what they add up to (REQ-TRADE-117 to
 * REQ-TRADE-119, REQ-TRADE-126). Nobody but the member reads a single report.
 */
@Service
@RequiredArgsConstructor
public class StopRatingService {

  private static final String WEB = "web";
  private static final int PERCENT = 100;

  private static final Comparator<RatingObject> FIXED_ORDER =
      Comparator.comparing(RatingObject::scale)
          .thenComparing(RatingObject::placeId, nullsFirst())
          .thenComparing(RatingObject::terminalId, nullsFirst())
          .thenComparing(RatingObject::commodityId, nullsFirst())
          .thenComparing(RatingObject::side, nullsFirst());

  private final StopRatingRepository reports;
  private final RouteDataSource data;
  private final StopRatingBudget budget;
  private final StopReportMetrics metrics;
  private final StopRatingNames names;
  private final LatestPatchChange patches;
  private final TradeRouteProperties properties;
  private final TradeRouteLiveSync liveSync;
  private final Clock clock;
  private final TransactionTemplate transaction;

  /**
   * Shows the danger of every place and the bugs of every terminal enough members rated.
   *
   * @param memberId the caller, whose own newest reports stand beside them
   * @param availabilityAt the terminals whose availability is shown as well
   * @return the aggregates of the current data version
   */
  @NotNull
  public StopRatings show(@NotNull UUID memberId, @NotNull Set<UUID> availabilityAt) {
    RouteData current = data.current();
    StopRatingRules rules = new StopRatingRules(current.catalogue());
    return new StopRatings(
        current.version(),
        newest(memberId, availabilityAt),
        rules.places().stream().sorted().toList(),
        ordered(current, rating -> isShown(rating.object(), availabilityAt)),
        rules.tradedAt(availabilityAt).stream().sorted(FIXED_ORDER).toList(),
        Arrays.stream(RatingScale.values()).map(this::rule).toList(),
        rules.terminalsAmong(availabilityAt).stream().sorted().toList(),
        properties.ratings().minMembers().value(),
        properties.ratings().minMembers().distribution());
  }

  @NotNull
  private RatingRule rule(@NotNull RatingScale scale) {
    return new RatingRule(scale, properties.ratings().halfLife().of(scale).toHours());
  }

  /**
   * Shows every aggregate, availability included.
   *
   * @return the aggregates of the current data version
   */
  @NotNull
  public StopRatingAggregates aggregates() {
    RouteData current = data.current();
    return new StopRatingAggregates(current.version(), ordered(current, _ -> true));
  }

  @NotNull
  @Unmodifiable
  private static List<RatingAggregate> ordered(
      @NotNull RouteData current, @NotNull Predicate<RatingAggregate> shown) {
    return current.ratings().byObject().values().stream()
        .filter(shown)
        .sorted(Comparator.comparing(RatingAggregate::object, FIXED_ORDER))
        .toList();
  }

  /**
   * Stores a member's report of the web.
   *
   * @param memberId the member
   * @param request what the member observed
   */
  public void report(@NotNull UUID memberId, @NotNull StopRatingRequest request) {
    report(memberId, request, WEB);
  }

  /**
   * Stores a member's report. A second one on the same object and UTC day replaces the first. The
   * route data is read before the transaction, which would hold its connection meanwhile.
   *
   * @param memberId the member
   * @param request what the member observed
   * @param origin through which client it came
   */
  public void report(
      @NotNull UUID memberId, @NotNull StopRatingRequest request, @NotNull String origin) {
    RatingScale scale = request.object().scale();
    budget.spend(memberId, scale);
    new StopRatingRules(data.current().catalogue()).require(request.object());
    transaction.executeWithoutResult(_ -> store(memberId, request, origin));
    metrics.count(scale, StopReportOutcome.STORED);
  }

  private void store(
      @NotNull UUID memberId, @NotNull StopRatingRequest request, @NotNull String origin) {
    RatingObject object = request.object();
    Instant now = clock.instant();
    reports.report(
        UUID.randomUUID(),
        memberId,
        object.scale().name(),
        object.placeId(),
        object.terminalId(),
        object.commodityId(),
        object.side() == null ? null : object.side().name(),
        request.value(),
        now,
        LocalDate.ofInstant(now, ZoneOffset.UTC),
        origin,
        null,
        null,
        RatingLife.lastFullHour(now));
    liveSync.reportsChanged(memberId);
  }

  /**
   * Lists a member's own counting reports.
   *
   * @param memberId the member
   * @return the reports, the newest first
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<OwnStopRating> own(@NotNull UUID memberId) {
    RatingLife life = lifeNow();
    List<StopRating> counting = countingOf(memberId, life);
    StopRatingNames.Names named = names.of(counting.stream().map(StopRating::object).toList());
    return counting.stream().map(report -> describe(report, life, named)).toList();
  }

  /**
   * Deletes one of a member's reports.
   *
   * @param memberId the member
   * @param reportId the report
   * @throws NotFoundException when the member has no such report
   */
  @Transactional
  public void delete(@NotNull UUID memberId, @NotNull UUID reportId) {
    if (reports.deleteOwn(reportId, memberId) == 0) {
      throw new NotFoundException("Stop rating not found");
    }
    liveSync.reportsChanged(memberId);
  }

  @NotNull
  private List<OwnLatestRating> newest(@NotNull UUID memberId, @NotNull Set<UUID> availabilityAt) {
    Map<RatingObject, OwnLatestRating> newest = new LinkedHashMap<>();
    for (StopRating report : countingOf(memberId, lifeNow())) {
      RatingObject object = report.object();
      if (isShown(object, availabilityAt)) {
        newest.putIfAbsent(
            object, new OwnLatestRating(object, report.getRating(), report.getReportedAt()));
      }
    }
    return List.copyOf(newest.values());
  }

  /** Reads a member's counting reports, the newest first. */
  @NotNull
  private List<StopRating> countingOf(@NotNull UUID memberId, @NotNull RatingLife life) {
    return reports.findByUserIdOrderByReportedAtDescIdAsc(memberId).stream()
        .filter(report -> life.counts(report.getScale(), report.getReportedAt()))
        .toList();
  }

  @NotNull
  private RatingLife lifeNow() {
    Instant now = clock.instant();
    return new RatingLife(properties.ratings(), now, patches.liveSince(now).orElse(null));
  }

  private static boolean isShown(@NotNull RatingObject object, @NotNull Set<UUID> availabilityAt) {
    return object.scale() != RatingScale.AVAILABILITY
        || (object.terminalId() != null && availabilityAt.contains(object.terminalId()));
  }

  @NotNull
  private static OwnStopRating describe(
      @NotNull StopRating report, @NotNull RatingLife life, @NotNull StopRatingNames.Names named) {
    RatingObject object = report.object();
    return new OwnStopRating(
        report.getId(),
        object,
        named.objectOf(object, LocaleContextHolder.getLocale()),
        named.commodityOf(object),
        report.getRating(),
        report.getReportedAt(),
        Math.toIntExact(Math.round(PERCENT * life.weight(object.scale(), report.getReportedAt()))),
        life.until(object.scale(), report.getReportedAt()));
  }

  @NotNull
  private static <T extends Comparable<? super T>> Comparator<@Nullable T> nullsFirst() {
    return Comparator.nullsFirst(Comparator.naturalOrder());
  }
}
