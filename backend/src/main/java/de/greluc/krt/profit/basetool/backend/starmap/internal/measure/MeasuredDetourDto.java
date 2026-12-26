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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import de.greluc.krt.profit.basetool.backend.travel.api.ClosedTunnel;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.Detour;
import java.util.List;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How a way differs from the one without a closed tunnel (REQ-MAP-005).
 *
 * @param closed the tunnels it leaves out
 * @param extraSeconds how much longer it takes, or {@code null} without a time
 * @param extraMetres how much longer it is in metres, negative when it is shorter
 */
public record MeasuredDetourDto(
    @NotNull @Unmodifiable List<LeftOut> closed,
    @Nullable Double extraSeconds,
    double extraMetres) {

  /** Copies the list. */
  public MeasuredDetourDto {
    closed = List.copyOf(closed);
  }

  /**
   * A tunnel the way leaves out.
   *
   * @param firstGateway the name of one gateway
   * @param secondGateway the name of the other
   * @param reason why it is closed
   */
  public record LeftOut(
      @NotNull String firstGateway, @NotNull String secondGateway, @NotNull ClosureReason reason) {

    @NotNull
    private static LeftOut of(@NotNull ClosedTunnel tunnel) {
      return new LeftOut(
          tunnel.connection().first().orbitName(),
          tunnel.connection().second().orbitName(),
          tunnel.reason());
    }
  }

  /**
   * Takes the detour of a leg.
   *
   * @param detour the detour, or {@code null}
   * @param timed whether the way has a flight time
   * @return the detour, or {@code null} without one
   */
  @Contract("null, _ -> null; !null, _ -> !null")
  @Nullable
  static MeasuredDetourDto of(@Nullable Detour detour, boolean timed) {
    return detour == null
        ? null
        : new MeasuredDetourDto(
            detour.closed().stream().map(LeftOut::of).toList(),
            timed ? detour.extraSeconds() : null,
            detour.extraMetres());
  }
}
