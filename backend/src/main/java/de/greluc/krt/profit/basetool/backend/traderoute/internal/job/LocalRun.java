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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A computation this replica runs or will run. Its published state is guarded by itself. */
final class LocalRun {

  private final UUID id;
  private final @Getter String fingerprint;
  private final @Getter RouteWork work;
  private final JobLane.Place place;
  private final AtomicReference<@Nullable Supplier<TradeRouteResult>> improvement =
      new AtomicReference<>();
  private volatile @Getter boolean cancelled;
  private volatile @Getter boolean leaseLost;

  /** Held while an improvement is described and stored, so that no older one follows it. */
  private final Object publication = new Object();

  private RouteRun state;
  private boolean over;

  /**
   * Creates a computation that waits.
   *
   * @param state what every replica sees of it
   * @param fingerprint the fingerprint of its request
   * @param work the computation
   * @param place its place in its lane
   */
  LocalRun(
      @NotNull RouteRun state,
      @NotNull String fingerprint,
      @NotNull RouteWork work,
      @NotNull JobLane.Place place) {
    this.id = state.id();
    this.state = state;
    this.fingerprint = fingerprint;
    this.work = work;
    this.place = place;
  }

  /**
   * Returns its id.
   *
   * @return the id
   */
  @NotNull
  UUID id() {
    return id;
  }

  /**
   * Whether its last state is stored or it was given up.
   *
   * @return {@code true} when nothing changes it any more
   */
  synchronized boolean isOver() {
    return over;
  }

  /**
   * Changes what every replica sees, unless the computation is over or counts as aborted.
   *
   * @param change the change; it stores the new state
   * @param last whether no change follows
   * @return whether it was made
   */
  synchronized boolean change(@NotNull UnaryOperator<RouteRun> change, boolean last) {
    if (over || leaseLost) {
      return false;
    }
    state = change.apply(state);
    over = last;
    return true;
  }

  /**
   * Notes the best result so far for the next publication.
   *
   * @param result describes the result
   */
  void improve(@NotNull Supplier<TradeRouteResult> result) {
    improvement.set(result);
  }

  /**
   * Describes and stores the best result not published yet.
   *
   * @param store stores the new state
   * @return whether there was one
   */
  boolean publish(@NotNull Consumer<RouteRun> store) {
    synchronized (publication) {
      Supplier<TradeRouteResult> next = improvement.getAndSet(null);
      if (next == null) {
        return false;
      }
      TradeRouteResult found = next.get();
      return change(
          run -> {
            RouteRun improved = run.withResult(found);
            store.accept(improved);
            return improved;
          },
          false);
    }
  }

  /** Ends the computation because every replica counts it as aborted. */
  void loseLease() {
    leaseLost = true;
    cancel();
  }

  /**
   * Ends the computation without a result.
   *
   * @return whether it had not begun yet
   */
  boolean cancel() {
    cancelled = true;
    return place.giveUp();
  }
}
