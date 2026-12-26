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

package de.greluc.krt.profit.basetool.backend.travel.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometrySource;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.StarmapGeometry;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps this replica's geometry (REQ-TRADE-043). It is built at startup and after every announced
 * change; a geometry a change made stale or that passed its age is replaced before the next caller
 * gets one, so a failed rebuild costs no more than a repeated read. Unchanged data keeps the
 * instance.
 *
 * <p>The data is read in a transaction of its own from one database snapshot, so a caller's
 * uncommitted changes never enter the geometry.
 */
@Slf4j
@Component
class TravelGeometryKeeper implements TravelGeometrySource {

  private static final double MILLIS_PER_SECOND = 1000;

  private final TravelCatalogueReader catalogue;
  private final TravelProperties properties;
  private final Clock clock;
  private final TransactionTemplate ownSnapshot;
  private final TravelTimes times;

  /** Counts the announced changes. */
  private final AtomicLong changes = new AtomicLong();

  /** Lets one thread build while the others wait for its result. */
  private final Lock building = new ReentrantLock();

  private volatile @Nullable Kept kept;

  /**
   * Creates the keeper, without a geometry yet.
   *
   * @param catalogue reads the data
   * @param properties the settings
   * @param clock tells a geometry's age
   * @param transactions opens the reading transaction
   */
  TravelGeometryKeeper(
      @NotNull TravelCatalogueReader catalogue,
      @NotNull TravelProperties properties,
      @NotNull Clock clock,
      @NotNull PlatformTransactionManager transactions) {
    this.catalogue = catalogue;
    this.properties = properties;
    this.clock = clock;
    this.ownSnapshot = new TransactionTemplate(transactions);
    this.ownSnapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    this.ownSnapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    this.ownSnapshot.setReadOnly(true);
    this.times =
        new TravelTimes(
            seconds(properties.time().alignment()), seconds(properties.time().crossing()));
  }

  @NotNull
  @Override
  public TravelGeometry current() {
    Kept latest = kept;
    return latest != null && isCurrent(latest) ? latest.geometry() : rebuild();
  }

  /**
   * Makes the geometry stale at the commit of a change to its data, ahead of whatever else acts on
   * the commit: no caller gets it any more once the change is announced (REQ-DATA-011).
   */
  @EventListener(TravelDataChangedEvent.class)
  @Order(Ordered.HIGHEST_PRECEDENCE)
  void onDataChanging() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(new StaleFromTheCommit());
    } else {
      changes.incrementAndGet();
    }
  }

  /** Builds the next geometry after a committed change, so the next caller need not wait for it. */
  @TransactionalEventListener(
      classes = TravelDataChangedEvent.class,
      phase = TransactionPhase.AFTER_COMMIT,
      fallbackExecution = true)
  void onDataChanged() {
    prepare();
  }

  /** Builds the first geometry, so the first caller need not wait for it. */
  @EventListener(ApplicationReadyEvent.class)
  void onStartup() {
    prepare();
  }

  private void prepare() {
    try {
      current();
    } catch (RuntimeException e) {
      log.warn("Could not build the travel geometry; the next caller tries again.", e);
    }
  }

  @NotNull
  private TravelGeometry rebuild() {
    building.lock();
    try {
      Kept previous = kept;
      if (previous != null && isCurrent(previous)) {
        return previous.geometry();
      }
      long change = changes.get();
      StarmapGeometry geometry =
          StarmapGeometry.of(
              Objects.requireNonNull(ownSnapshot.execute(_ -> catalogue.read()), "facts"), times);
      if (previous != null && previous.geometry().version().equals(geometry.version())) {
        geometry = previous.geometry();
      } else {
        log.info("Built the travel geometry {}.", geometry.version());
      }
      kept = new Kept(geometry, change, clock.instant());
      return geometry;
    } finally {
      building.unlock();
    }
  }

  private static double seconds(@NotNull Duration duration) {
    return duration.toMillis() / MILLIS_PER_SECOND;
  }

  private boolean isCurrent(@NotNull Kept candidate) {
    return candidate.change() == changes.get()
        && clock.instant().isBefore(candidate.readAt().plus(properties.geometry().maxAge()));
  }

  /**
   * Counts a change at its commit, which a transactional listener does only after an announcement.
   */
  private final class StaleFromTheCommit implements TransactionSynchronization {

    @Override
    public int getOrder() {
      return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void afterCommit() {
      changes.incrementAndGet();
    }
  }

  /**
   * The geometry in use.
   *
   * @param geometry the geometry
   * @param change the number of changes announced before its data was read
   * @param readAt when its data was read
   */
  private record Kept(@NotNull StarmapGeometry geometry, long change, @NotNull Instant readAt) {}
}
