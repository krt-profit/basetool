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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Everything a computation's result depends on (REQ-TRADE-040). It holds the effective values and
 * nothing that tells whose request it is, so equal inputs of two members have equal fingerprints.
 *
 * @param kind what is computed
 * @param dataVersion the data it is computed on
 * @param pricesSyncedAt the time the result names for that data
 * @param alternatives how many routes a search shows beside the best one
 * @param query the engine's query
 * @param safetyMarginPercent the margin the offers are planned with
 * @param drives the different drives that fly
 * @param estimatedShip whether a ship makes the result an estimate, which its routes tell
 * @param avoided what the ships must not fly through
 * @param largestShip the size of the largest ship, or {@code null} when unknown
 * @param edit what an edit step changes, or {@code null} for a search
 */
public record RouteFingerprint(
    @NotNull RouteJobKind kind,
    @NotNull String dataVersion,
    @Nullable Instant pricesSyncedAt,
    int alternatives,
    @NotNull RouteQuery query,
    int safetyMarginPercent,
    @NotNull @Unmodifiable Set<QuantumDrive> drives,
    boolean estimatedShip,
    @NotNull Avoidances avoided,
    @Nullable LandingPadSize largestShip,
    @Nullable Record edit) {

  private static final String DEMAND_BASIS = "forecast-only";

  /** Copies the drives. */
  public RouteFingerprint {
    drives = Set.copyOf(drives);
  }

  /**
   * Reads the effective inputs of a request.
   *
   * @param kind what is computed
   * @param request the checked request
   * @param alternatives how many routes a search shows beside the best one
   * @param edit what an edit step changes, a public record, or {@code null} for a search
   * @return the inputs
   */
  @NotNull
  public static RouteFingerprint of(
      @NotNull RouteJobKind kind,
      @NotNull ResolvedRequest request,
      int alternatives,
      @Nullable Record edit) {
    TravelConditions travel = request.travel();
    return new RouteFingerprint(
        kind,
        request.data().version(),
        request.data().pricesSyncedAt(),
        alternatives,
        request.query(),
        request.request().safetyMarginPercent(),
        Set.copyOf(travel.drives()),
        request.hasEstimatedShip(),
        travel.avoided(),
        travel.largestShip(),
        edit);
  }

  /**
   * Computes the digest equal inputs share.
   *
   * @return the digest in hexadecimal
   */
  @NotNull
  public String digest() {
    return HexFormat.of().formatHex(CanonicalDigest.of(List.of(DEMAND_BASIS, this)));
  }
}
