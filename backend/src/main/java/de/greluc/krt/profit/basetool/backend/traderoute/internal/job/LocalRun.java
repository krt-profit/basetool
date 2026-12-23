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
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A computation this replica runs or will run. Its published state is guarded by itself. */
final class LocalRun {

  private final @Getter String fingerprint;
  private final @Getter RouteWork work;
  private final JobLane.Place place;
  private final AtomicReference<@Nullable Supplier<TradeRouteResult>> improvement =
      new AtomicReference<>();
  private volatile @Getter boolean cancelled;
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
  synchronized UUID id() {
    return state.id();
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
   * Changes what every replica sees, unless the computation is over.
   *
   * @param change the change; it stores the new state
   * @param last whether no change follows
   * @return whether it was made
   */
  synchronized boolean change(@NotNull UnaryOperator<RouteRun> change, boolean last) {
    if (over) {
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
   * Takes the best result not published yet.
   *
   * @return the result, or nothing when the last publication is up to date
   */
  @NotNull
  Optional<Supplier<TradeRouteResult>> takeImprovement() {
    return Optional.ofNullable(improvement.getAndSet(null));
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
