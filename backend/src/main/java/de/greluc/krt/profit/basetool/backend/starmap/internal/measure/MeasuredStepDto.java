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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The way from one point of a path to the next.
 *
 * @param kind how it is flown
 * @param metres its length in metres, zero for a jump tunnel
 * @param entryGateway the gateway a jump tunnel is entered at, or {@code null}
 * @param exitGateway the gateway it is left at, or {@code null}
 */
public record MeasuredStepDto(
    @NotNull Kind kind,
    double metres,
    @Nullable String entryGateway,
    @Nullable String exitGateway) {

  /** How a step is flown. */
  public enum Kind {

    /** A quantum jump along a straight line. */
    JUMP,

    /** Over the surface of the body both points stand on. */
    ARC,

    /** Through a jump tunnel. */
    TUNNEL
  }

  /**
   * Takes a section of a path.
   *
   * @param section the section
   * @return the step
   */
  @NotNull
  static MeasuredStepDto of(@NotNull PathSection section) {
    return switch (section) {
      case PathSection.Jump(double metres) -> new MeasuredStepDto(Kind.JUMP, metres, null, null);
      case PathSection.Arc(double metres) -> new MeasuredStepDto(Kind.ARC, metres, null, null);
      case PathSection.Crossing(JumpEdge edge) ->
          new MeasuredStepDto(
              Kind.TUNNEL, section.metres(), edge.from().orbitName(), edge.to().orbitName());
    };
  }
}
