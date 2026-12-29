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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Route tasks whose computation a test controls. */
final class TestTasks {

  static final Instant NEVER = Instant.MAX;

  private TestTasks() {}

  static RouteTask search(String fingerprint, RouteWork work) {
    return task(RouteJobKind.SEARCH, 2, fingerprint, NEVER, work);
  }

  static RouteTask edit(String fingerprint, RouteWork work) {
    return task(RouteJobKind.REPLAN, 2, fingerprint, NEVER, work);
  }

  /** An edit step whose ship has a loadout only its member may see. */
  static RouteTask editWith(String fingerprint, UUID loadoutId, RouteWork work) {
    RouteJobShip ship =
        new RouteJobShip(
            new UUID(1, 1),
            new UUID(1, 2),
            96,
            new RouteShipValues(96, List.of(1, 8), true, null),
            new RouteJobLoadout(loadoutId, false, List.of()));
    return new RouteTask(
        RouteJobKind.REPLAN, 2, fingerprint, NEVER, request(), List.of(ship), 0, work);
  }

  static RouteTask task(
      RouteJobKind kind, int stops, String fingerprint, Instant currentUntil, RouteWork work) {
    return new RouteTask(kind, stops, fingerprint, currentUntil, request(), List.of(), 0, work);
  }

  static RouteRequest request() {
    return new RouteRequest(
        List.of(new RouteShipEntry(new UUID(1, 1), null, null, null, 0, 1_000L, null, null)),
        3,
        false,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        0);
  }

  static TradeRouteResult result(String dataVersion) {
    return TradeRouteResult.ofRoutes(dataVersion, Instant.EPOCH, List.of());
  }

  /** A computation that ends at once. */
  static RouteWork answers(String dataVersion, Instant currentUntil) {
    return (_, _) -> new RouteWork.Outcome(result(dataVersion), true, currentUntil);
  }

  /** A computation that goes on until it is stopped or let go, then answers what it has. */
  static final class Held implements RouteWork {

    final CountDownLatch begun = new CountDownLatch(1);
    final AtomicInteger runs = new AtomicInteger();
    final AtomicReference<String> improvement = new AtomicReference<>();
    final AtomicBoolean letGo = new AtomicBoolean();
    final AtomicBoolean stoppedEarly = new AtomicBoolean();

    @Override
    public Outcome run(Consumer<Supplier<TradeRouteResult>> improved, BooleanSupplier stopped) {
      runs.incrementAndGet();
      begun.countDown();
      String last = "nothing";
      while (!letGo.get() && !stopped.getAsBoolean()) {
        String next = improvement.getAndSet(null);
        if (next != null) {
          last = next;
          improved.accept(() -> result(next));
        }
        Thread.onSpinWait();
      }
      stoppedEarly.set(!letGo.get());
      return new Outcome(result(last), letGo.get(), NEVER);
    }
  }
}
