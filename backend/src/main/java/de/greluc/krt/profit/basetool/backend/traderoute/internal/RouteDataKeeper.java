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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import de.greluc.krt.profit.basetool.backend.kernel.FirstAtCommit;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometrySource;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps this replica's route data while the tool is switched on (REQ-TRADE-043, REQ-TRADE-169). It
 * is replaced after every announced change, with a new geometry and once it passed its age, always
 * before the next caller gets it; unchanged data keeps the instance. While the tool is off a caller
 * gets data nothing keeps.
 *
 * <p>The catalogue is read in a transaction of its own from one database snapshot, so no sync shows
 * half its rows and a caller's uncommitted changes never enter the data.
 */
@Slf4j
@Component
class RouteDataKeeper implements RouteDataSource {

  private final RouteCatalogueReader reader;
  private final RouteRatingSource ratings;
  private final TravelGeometrySource geometries;
  private final TradeRouteSwitch tool;
  private final TradeRouteLiveSync liveSync;
  private final TradeRouteProperties properties;
  private final TradePriceLimits priceLimits;
  private final Clock clock;
  private final TransactionTemplate ownSnapshot;

  /** Counts the announced changes. */
  private final AtomicLong changes = new AtomicLong();

  /** Lets one thread build while the others wait for its result. */
  private final Lock building = new ReentrantLock();

  private volatile @Nullable Kept kept;

  /**
   * Creates the keeper, without data yet.
   *
   * @param reader reads the catalogue
   * @param ratings aggregates the members' reports
   * @param geometries gives the current geometry
   * @param tool tells whether the tool is on
   * @param liveSync announces a new data version
   * @param properties the settings
   * @param priceLimits the age limits of a price
   * @param clock tells the data's age
   * @param transactions opens the reading transaction
   */
  RouteDataKeeper(
      @NotNull RouteCatalogueReader reader,
      @NotNull RouteRatingSource ratings,
      @NotNull TravelGeometrySource geometries,
      @NotNull TradeRouteSwitch tool,
      @NotNull TradeRouteLiveSync liveSync,
      @NotNull TradeRouteProperties properties,
      @NotNull TradePriceLimits priceLimits,
      @NotNull Clock clock,
      @NotNull PlatformTransactionManager transactions) {
    this.reader = reader;
    this.ratings = ratings;
    this.geometries = geometries;
    this.tool = tool;
    this.liveSync = liveSync;
    this.properties = properties;
    this.priceLimits = priceLimits;
    this.clock = clock;
    this.ownSnapshot = new TransactionTemplate(transactions);
    this.ownSnapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    this.ownSnapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    this.ownSnapshot.setReadOnly(true);
  }

  @NotNull
  @Override
  public RouteData current() {
    TravelGeometry geometry = geometries.current();
    if (!tool.isEnabled()) {
      kept = null;
      return read(geometry);
    }
    Kept latest = kept;
    return latest != null && isCurrent(latest, geometry) ? latest.data() : rebuild(geometry);
  }

  /**
   * Tells when the data in use was read or last found unchanged.
   *
   * @return the time, or nothing while none is kept
   */
  @NotNull
  Optional<Instant> readAt() {
    return Optional.ofNullable(kept).map(Kept::readAt);
  }

  /**
   * Makes the data stale at the commit of a change to it, ahead of whatever else acts on the
   * commit: no caller gets it any more once the change is announced (REQ-DATA-011).
   */
  @EventListener({TradeCatalogueChangedEvent.class, TravelDataChangedEvent.class})
  @Order(Ordered.HIGHEST_PRECEDENCE)
  void onDataChanging() {
    FirstAtCommit.run(changes::incrementAndGet);
  }

  /** Builds the next data after a committed change, so the next caller need not wait for it. */
  @TransactionalEventListener(
      classes = {TradeCatalogueChangedEvent.class, TravelDataChangedEvent.class},
      phase = TransactionPhase.AFTER_COMMIT,
      fallbackExecution = true)
  void onDataChanged() {
    check();
  }

  /**
   * Brings the data up to date and drops it once the tool is off, so that no job waits for the
   * first data and another replica's changes arrive without one.
   */
  @Scheduled(
      fixedDelayString = "${traderoute.snapshot.check-interval:PT1M}",
      initialDelayString = "${traderoute.snapshot.check-interval:PT1M}")
  void check() {
    try {
      if (tool.isEnabled()) {
        current();
      } else {
        kept = null;
      }
    } catch (RuntimeException e) {
      log.warn("Could not build the route data; the next caller tries again.", e);
    }
  }

  @NotNull
  private RouteData rebuild(@NotNull TravelGeometry geometry) {
    building.lock();
    try {
      Kept previous = kept;
      if (previous != null && isCurrent(previous, geometry)) {
        return previous.data();
      }
      long change = changes.get();
      RouteData data = read(geometry);
      if (previous != null && previous.data().version().equals(data.version())) {
        RouteData confirmed = previous.data().withPricesSyncedAt(data.pricesSyncedAt());
        kept = new Kept(confirmed, change, clock.instant());
        return confirmed;
      }
      kept = new Kept(data, change, clock.instant());
      log.info("Built the route data {}.", data.version());
      if (previous != null) {
        liveSync.dataVersionBuilt();
      }
      return data;
    } finally {
      building.unlock();
    }
  }

  @NotNull
  private RouteData read(@NotNull TravelGeometry geometry) {
    Instant now = clock.instant();
    Stored stored = Objects.requireNonNull(ownSnapshot.execute(_ -> stored(now)));
    PriceRules rules = properties.priceRules(priceLimits);
    byte[] digest =
        CanonicalDigest.of(
            List.of(
                geometry.version(),
                stored.catalogue(),
                stored.ratings(),
                rules.limits(),
                rules.minBuyGrade(),
                rules.maxSellGrade()));
    return new RouteData(
        stored.catalogue(),
        geometry,
        rules,
        stored.ratings(),
        HexFormat.of().formatHex(digest),
        stored.pricesSyncedAt());
  }

  @NotNull
  private Stored stored(@NotNull Instant now) {
    return new Stored(reader.read(), ratings.at(now), reader.pricesSyncedAt());
  }

  // A sync that another replica ran shows by its recorded time.
  private boolean isCurrent(@NotNull Kept candidate, @NotNull TravelGeometry geometry) {
    return candidate.change() == changes.get()
        && candidate.data().geometry().version().equals(geometry.version())
        && Objects.equals(candidate.data().pricesSyncedAt(), reader.pricesSyncedAt())
        && clock.instant().isBefore(candidate.readAt().plus(properties.snapshot().maxAge()));
  }

  /**
   * What one database snapshot holds.
   *
   * @param catalogue the terminals, commodities and prices
   * @param ratings the aggregates of the members' reports
   * @param pricesSyncedAt when the prices were last synced, or {@code null} when nobody knows
   */
  private record Stored(
      @NotNull RouteCatalogue catalogue,
      @NotNull RouteRatings ratings,
      @Nullable Instant pricesSyncedAt) {}

  /**
   * The data in use.
   *
   * @param data the data
   * @param change the number of changes announced before it was read
   * @param readAt when it was read
   */
  private record Kept(@NotNull RouteData data, long change, @NotNull Instant readAt) {}
}
