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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.UnknownRouteReference;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatedRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteShipResolver;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.MarketToday;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.RouteBaseline;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.RouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation.ShipsToday;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobBudget;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteTask;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteWork;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Computes a stored route anew on its stops and compares it with what was stored (REQ-TRADE-084 to
 * REQ-TRADE-086).
 */
@Service
@RequiredArgsConstructor
public class RouteReopening {

  private static final Set<TradeRouteProblemCode> HOLD_REFUSALS =
      Set.of(
          TradeRouteProblemCode.TRADE_ROUTE_SHIP_CARGO_UNKNOWN,
          TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_CARGO,
          TradeRouteProblemCode.TRADE_ROUTE_SHIP_RESERVE_ABOVE_CAPACITY);

  private final JobBudget budget;
  private final RouteShipResolver ships;
  private final EditPreparation preparation;
  private final RouteEditComputation computation;
  private final RouteDeviations deviations;
  private final RouteDataSource source;
  private final RouteJobs jobs;
  private final Clock clock;

  /**
   * Plans the cargo of a stored route on today's data. A route that cannot be computed any more
   * gives a job too: its result is the stored route with the deviations that say why.
   *
   * @param stored the stored route
   * @param owner who asks
   * @param admission looks at what counts in the job before it starts; what it throws reaches the
   *     caller and no job starts
   * @param refreshed takes the stored request with today's route once the computation ran to its
   *     end, on the thread that computed it, or {@code null} when nothing is stored
   * @return the job
   * @throws TradeRouteProblemException when the member's budget is used up or the fast lane has no
   *     room
   */
  @NotNull
  public ReopenedRoute reopen(
      @NotNull StoredRoute stored,
      @NotNull JobOwner owner,
      @NotNull Consumer<MemberHoldings> admission,
      @Nullable Consumer<RouteContent> refreshed) {
    return reopen(stored, owner, RouteEcho.FULL, admission, refreshed);
  }

  /**
   * Plans the cargo of a stored route on today's data and stores nothing.
   *
   * @param stored the stored route, its ships without the drives the owner of the job may not see
   * @param owner who asks
   * @param echo what the job tells about the ships
   * @return the job
   * @throws TradeRouteProblemException when the member's budget is used up or the fast lane has no
   *     room
   */
  @NotNull
  public ReopenedRoute reopen(
      @NotNull StoredRoute stored, @NotNull JobOwner owner, @NotNull RouteEcho echo) {
    return reopen(stored, owner, echo, _ -> {}, null);
  }

  @NotNull
  private ReopenedRoute reopen(
      @NotNull StoredRoute stored,
      @NotNull JobOwner owner,
      @NotNull RouteEcho echo,
      @NotNull Consumer<MemberHoldings> admission,
      @Nullable Consumer<RouteContent> refreshed) {
    budget.spend(owner.memberId());
    RouteContent content = stored.content();
    List<RouteShipEntry> asked = content.getRequest().ships();
    Set<UUID> owned = ships.ownedShips(asked, owner.memberId());
    Set<Integer> standIns =
        entriesOf(
            asked, entry -> entry.hangarShipId() != null && !owned.contains(entry.hangarShipId()));
    Set<Integer> gone = positionsOf(asked, standIns);
    RouteRequest request =
        content.getRequest().withShips(withoutGone(asked, owned, content.getShips()));
    PreparedEdit edit;
    try {
      edit = preparation.recheck(request, content.getRoute(), standIns, echo.grids(), owner);
    } catch (TradeRouteProblemException refused) {
      return new ReopenedRoute(
          started(
              echo.ofStored(notComputable(stored, request, gone, refused, owner)),
              stored,
              owner,
              admission),
          ReopenedRoute.State.NOT_COMPUTABLE);
    }
    Inputs inputs =
        new Inputs(
            stored.id(),
            stored.contentVersion(),
            baselineOf(content),
            new ShipsToday(
                echo.shipsOf(edit.request().request(), edit.request().ships()),
                gone,
                Set.of(),
                Set.of()),
            edit.inputs(),
            refreshed != null);
    RouteTask task =
        RouteEdits.taskOf(
            RouteJobKind.REPLAN,
            edit,
            inputs,
            (_, stopped) -> compute(edit, inputs, content.getRequest(), refreshed, stopped));
    return new ReopenedRoute(
        started(echo.of(task), stored, owner, admission),
        gone.isEmpty() ? ReopenedRoute.State.COMPUTABLE : ReopenedRoute.State.SHIP_AS_TYPE);
  }

  @NotNull
  private RouteWork.Outcome compute(
      @NotNull PreparedEdit edit,
      @NotNull Inputs inputs,
      @NotNull RouteRequest storedRequest,
      @Nullable Consumer<RouteContent> refreshed,
      @NotNull BooleanSupplier stopped) {
    RouteWork.Outcome outcome = computation.replan(edit, stopped);
    TradeRouteResult result = outcome.result();
    TradeRoute route = result.routes().getFirst();
    TradeRouteDeviations found =
        deviations.between(
            inputs.baseline(),
            route,
            new MarketToday(
                edit.request().data(),
                clock.instant(),
                edit.inputs().marks(),
                edit.request().request()),
            inputs.ships());
    if (refreshed != null && outcome.complete()) {
      refreshed.accept(
          new RouteContent(storedRequest, inputs.ships().ships(), route, result.dataVersion()));
    }
    return new RouteWork.Outcome(
        result.withDeviations(found), outcome.complete(), outcome.currentUntil());
  }

  @NotNull
  private RouteTask notComputable(
      @NotNull StoredRoute stored,
      @NotNull RouteRequest request,
      @NotNull Set<Integer> gone,
      @NotNull TradeRouteProblemException refused,
      @NotNull JobOwner owner) {
    RouteContent content = stored.content();
    RouteBaseline baseline = baselineOf(content);
    RouteData data = source.current();
    Instant now = clock.instant();
    TradeRouteProblemCode refusal = refused.getProblemCode();
    TradeRouteDeviations found =
        deviations.notComputable(
            baseline,
            new MarketToday(data, now, List.of(), request),
            new ShipsToday(
                List.of(),
                gone,
                withoutRoom(request.ships(), refusal, owner),
                positionsOf(request.ships(), refusedEntry(refused))),
            Set.copyOf(refused.getUnreachableSystems()));
    Instant currentUntil = data.currentUntil(data.snapshotAt(now).offers().stream());
    RouteWork.Outcome outcome =
        new RouteWork.Outcome(
            TradeRouteResult.notComputable(
                content.getDataVersion(),
                RatedRoutes.of(content, data.catalogue().terminals(), data.ratings()),
                refusal,
                refused.getUnknownReference(),
                found),
            true,
            currentUntil);
    return new RouteTask(
        RouteJobKind.REPLAN,
        content.getStopCount(),
        HexFormat.of()
            .formatHex(
                CanonicalDigest.of(
                    new Refused(
                        stored.id(),
                        stored.contentVersion(),
                        data.version(),
                        baseline,
                        refusal,
                        refused.getUnknownReference(),
                        found))),
        currentUntil,
        request,
        content.getShips(),
        0,
        (_, _) -> outcome);
  }

  /** Starts the job once it is admitted, so that a refused one leaves no computation behind. */
  @NotNull
  private RouteJob started(
      @NotNull RouteTask told,
      @NotNull StoredRoute stored,
      @NotNull JobOwner owner,
      @NotNull Consumer<MemberHoldings> admission) {
    RouteTask task = told.withBasedOn(stored.basedOn());
    admission.accept(task.holdings());
    return jobs.start(task, owner);
  }

  @NotNull
  private static RouteBaseline baselineOf(@NotNull RouteContent content) {
    return new RouteBaseline(content.getRoute(), content.getShips());
  }

  /** Replaces each hangar ship the member no longer has by the type it was stored with. */
  @NotNull
  private static List<RouteShipEntry> withoutGone(
      @NotNull List<RouteShipEntry> entries,
      @NotNull Set<UUID> owned,
      @NotNull List<RouteJobShip> stored) {
    List<RouteShipEntry> kept = new ArrayList<>();
    int position = 0;
    for (RouteShipEntry entry : entries) {
      UUID ship = entry.hangarShipId();
      kept.add(
          ship == null || owned.contains(ship)
              ? entry
              : entry.asType(stored.get(position).shipTypeId()));
      position += entry.ships();
    }
    return kept;
  }

  /** Finds the hangar ships without room for cargo, when a hold is what keeps the route back. */
  @NotNull
  private Set<Integer> withoutRoom(
      @NotNull List<RouteShipEntry> entries,
      @NotNull TradeRouteProblemCode refusal,
      @NotNull JobOwner owner) {
    if (!HOLD_REFUSALS.contains(refusal)) {
      return Set.of();
    }
    Set<UUID> full = ships.shipsWithoutRoom(entries, owner.memberId());
    return positionsOf(
        entries,
        entriesOf(
            entries, entry -> entry.hangarShipId() != null && full.contains(entry.hangarShipId())));
  }

  @NotNull
  private static Set<Integer> refusedEntry(@NotNull TradeRouteProblemException refused) {
    return Stream.ofNullable(refused.getShipEntry()).collect(Collectors.toSet());
  }

  @NotNull
  private static Set<Integer> entriesOf(
      @NotNull List<RouteShipEntry> entries, @NotNull Predicate<RouteShipEntry> wanted) {
    return IntStream.range(0, entries.size())
        .filter(index -> wanted.test(entries.get(index)))
        .boxed()
        .collect(Collectors.toSet());
  }

  /** Finds the ships of some entries, each entry standing for as many ships as it counts. */
  @NotNull
  private static Set<Integer> positionsOf(
      @NotNull List<RouteShipEntry> entries, @NotNull Set<Integer> wanted) {
    Set<Integer> positions = new HashSet<>();
    int position = 0;
    for (int index = 0; index < entries.size(); index++) {
      int next = position + entries.get(index).ships();
      if (wanted.contains(index)) {
        positions.addAll(IntStream.range(position, next).boxed().toList());
      }
      position = next;
    }
    return positions;
  }

  /**
   * Everything a computed result depends on beside the request. The route's id and whether its
   * snapshot is refreshed are part of it, so that an opening that refreshes the snapshot never
   * shares a computation that does not.
   *
   * @param routeId the stored route
   * @param contentVersion the counter of its content
   * @param baseline what the result is compared with
   * @param ships what became of the ships
   * @param edit the stops and the cargo so far
   * @param refreshes whether the computation writes the route's new snapshot
   */
  public record Inputs(
      @NotNull UUID routeId,
      long contentVersion,
      @NotNull RouteBaseline baseline,
      @NotNull ShipsToday ships,
      @NotNull EditInputs edit,
      boolean refreshes) {}

  /**
   * Everything the answer to a route that cannot be computed depends on.
   *
   * @param routeId the stored route
   * @param contentVersion the counter of its content
   * @param dataVersion the data it was tried on
   * @param baseline the stored route
   * @param refusal why it cannot be computed
   * @param unknownReference the id that names nothing any more, or {@code null}
   * @param deviations what became of it
   */
  public record Refused(
      @NotNull UUID routeId,
      long contentVersion,
      @NotNull String dataVersion,
      @NotNull RouteBaseline baseline,
      @NotNull TradeRouteProblemCode refusal,
      @Nullable UnknownRouteReference unknownReference,
      @NotNull TradeRouteDeviations deviations) {}
}
