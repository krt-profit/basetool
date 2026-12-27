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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A computation this replica runs or will run. Its published state is guarded by itself. */
final class LocalRun {

  private final UUID id;
  private final @Getter JobTicket starter;
  private final @Getter RouteWork work;
  private final JobLane.Place place;
  private final AtomicReference<@Nullable Supplier<TradeRouteResult>> improvement =
      new AtomicReference<>();
  private volatile @Getter boolean cancelled;
  private volatile @Getter boolean leaseLost;

  /** Held while an improvement is described and stored, so that no older one follows it. */
  private final Object publication = new Object();

  private RouteRun state;
  private @Nullable RouteRun last;
  private boolean over;

  /**
   * Creates a computation that waits.
   *
   * @param state what every replica sees of it
   * @param starter the job that started it; others may have joined or replaced it since
   * @param work the computation
   * @param place its place in its lane
   */
  LocalRun(
      @NotNull RouteRun state,
      @NotNull JobTicket starter,
      @NotNull RouteWork work,
      @NotNull JobLane.Place place) {
    this.id = state.id();
    this.state = state;
    this.starter = starter;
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
   * Whether its last state is stored or nobody waits for it any more.
   *
   * @return {@code true} when nothing changes it any more
   */
  synchronized boolean isOver() {
    return over;
  }

  /**
   * Changes what every replica sees, unless its end is settled or it counts as aborted.
   *
   * @param change the change
   * @param store stores the new state and tells whether the computation still counts as alive
   * @return whether the new state is stored
   */
  synchronized boolean change(
      @NotNull UnaryOperator<RouteRun> change, @NotNull Predicate<RouteRun> store) {
    if (last != null || over || leaseLost) {
      return false;
    }
    RouteRun next = change.apply(state);
    if (!stored(next, store)) {
      return false;
    }
    state = next;
    return true;
  }

  /**
   * Stores the last state. The first call settles it, so that a repeated one stores the same and
   * nothing else follows.
   *
   * @param end makes the last state
   * @param store stores it and tells whether it took effect; it does not once another replica
   *     counted the computation as aborted
   * @return whether this call's end took effect, which is told once at most
   */
  synchronized boolean end(
      @NotNull UnaryOperator<RouteRun> end, @NotNull Predicate<RouteRun> store) {
    if (over || leaseLost) {
      return false;
    }
    if (last == null) {
      last = end.apply(state);
    }
    over = stored(last, store);
    return over;
  }

  /**
   * Returns the last state, which {@link #end} has settled.
   *
   * @return the state
   */
  @NotNull
  synchronized RouteRun last() {
    return Objects.requireNonNull(last);
  }

  private boolean stored(@NotNull RouteRun next, @NotNull Predicate<RouteRun> store) {
    boolean alive = store.test(next);
    if (!alive) {
      loseLease();
    }
    return alive;
  }

  /** Ends the computation because nobody waits for it any more. */
  void abandon() {
    synchronized (this) {
      over = true;
    }
    cancel();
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
   * Describes and stores the best result not published yet. One that could not be stored waits for
   * the next call unless a better one came meanwhile.
   *
   * @param store stores the new state and tells whether the computation still counts as alive
   * @return whether there was one
   */
  boolean publish(@NotNull Predicate<RouteRun> store) {
    synchronized (publication) {
      Supplier<TradeRouteResult> next = improvement.getAndSet(null);
      if (next == null) {
        return false;
      }
      TradeRouteResult found = next.get();
      try {
        return change(run -> run.improvedTo(found), store);
      } catch (RouteJobsUnavailableException e) {
        improvement.compareAndSet(null, () -> found);
        throw e;
      }
    }
  }

  /**
   * Stores how many computations are before this one while it waits, when that changed.
   *
   * @param store stores the new state and tells whether the computation still counts as alive
   * @return whether it changed
   */
  synchronized boolean moveUp(@NotNull Predicate<RouteRun> store) {
    int ahead = place.ahead();
    return state.status() == RouteJobStatus.QUEUED
        && state.ahead() != ahead
        && change(run -> run.withAhead(ahead), store);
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
