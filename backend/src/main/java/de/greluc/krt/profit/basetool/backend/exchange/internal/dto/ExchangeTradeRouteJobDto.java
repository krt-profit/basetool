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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A route job as its member and client see it (REQ-TXCH-011).
 *
 * @param id its id
 * @param kind what it computes
 * @param status where it stands
 * @param createdAt when it was started
 * @param startedAt when it began to run, or {@code null} while it waits
 * @param endedAt when it ended, or {@code null} before
 * @param deadlineSeconds how long it may run
 * @param request the request it computes, every reference by its Basetool id
 * @param ships the ships it computes with, one entry per ship
 * @param defaultLoadouts whether every hangar ship counts with its default loadout
 * @param frozenShipValues whether some ship counts with the values it was shared with, which the
 *     request does not carry
 * @param droppedAvoidances how many avoided systems and connections no longer exist
 * @param ahead how many computations run or wait before it, 0 once it began
 * @param improvements how many better results it published while it ran
 * @param result the result, the best one so far while a search runs, or {@code null} before
 */
public record ExchangeTradeRouteJobDto(
    @NotNull UUID id,
    @NotNull RouteJobKind kind,
    @NotNull ExchangeTradeJobStatus status,
    @NotNull Instant createdAt,
    @Nullable Instant startedAt,
    @Nullable Instant endedAt,
    long deadlineSeconds,
    @NotNull ExchangeTradeRouteRequestDto request,
    @NotNull List<ExchangeTradeJobShipDto> ships,
    boolean defaultLoadouts,
    boolean frozenShipValues,
    int droppedAvoidances,
    int ahead,
    int improvements,
    @Nullable ExchangeTradeRouteResultDto result) {

  /**
   * A ship a job computes with.
   *
   * @param shipTypeBt its ship type
   * @param hangarShip the exchange id of the member's ship, absent for a ship type
   * @param plannedScu the hold it plans with, in SCU
   * @param quantumDriveBt its quantum drive, or {@code null} when unknown
   * @param loadout what a stored loadout means for it, absent when it counts with the default one
   */
  public record ExchangeTradeJobShipDto(
      @NotNull UUID shipTypeBt,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable UUID hangarShip,
      int plannedScu,
      @Nullable UUID quantumDriveBt,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable ExchangeTradeJobLoadoutDto loadout) {}

  /**
   * What a stored loadout means for a hangar ship of a job.
   *
   * @param loadoutId the loadout that counts, absent when the chosen one is gone and none is active
   * @param chosenGone whether the ship does not have the chosen loadout, so the active one counts
   * @param craftedDrive whether its quantum drive flies with the values it was crafted with
   * @param standIns the slots the route depends on where the factory part counts instead
   */
  public record ExchangeTradeJobLoadoutDto(
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable UUID loadoutId,
      boolean chosenGone,
      boolean craftedDrive,
      @NotNull List<ExchangeTradeStandInDto> standIns) {}

  /**
   * A slot where the factory part counts instead of what the loadout sets.
   *
   * @param slot the slot's path
   * @param slotKind the equipment it takes, absent when it is no longer a slot
   * @param reason why the factory part counts
   */
  public record ExchangeTradeStandInDto(
      @NotNull String slot,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable LoadoutSlotKind slotKind,
      @NotNull StandInReason reason) {}

  /**
   * The result of a job.
   *
   * @param dataVersion the data version it was computed with
   * @param dataAt when the prices of that data were last synced, absent when nobody knows
   * @param routes the routes, the best first
   * @param candidates the terminals for one more stop, or {@code null} for another kind of job
   * @param alternatives what else a stop can load, or {@code null} for another kind of job
   * @param refusal why there is no route, or {@code null}
   * @param unknownReferenceBt the id of an opened route's request that names nothing any more, else
   *     {@code null}
   * @param deviations what became of an opened route since its snapshot, else {@code null}
   */
  public record ExchangeTradeRouteResultDto(
      @NotNull String dataVersion,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Instant dataAt,
      @NotNull List<ExchangeTradeRouteDto> routes,
      @Nullable ExchangeTradeCandidatesDto candidates,
      @Nullable List<ExchangeTradeAlternativeDto> alternatives,
      @Nullable TradeRouteProblemCode refusal,
      @Nullable UUID unknownReferenceBt,
      @Nullable ExchangeTradeDeviationsDto deviations) {}
}
