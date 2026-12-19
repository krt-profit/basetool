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

package de.greluc.krt.profit.basetool.backend.blueprint.internal.quality;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A modifier's value over the ingredient quality: its ordered segments, or the band when it has
 * none (p4kx formula version 1, "Modifier inputs"; REQ-INV-074).
 *
 * @param stepped whether a segment takes one endpoint instead of interpolating
 * @param segments the segments in their authored order, possibly empty
 * @param band the band used when there are no segments, or {@code null}
 */
public record QualityCurve(
    boolean stepped,
    @NotNull @Unmodifiable List<CurveSegment> segments,
    @Nullable CurveSegment band) {

  /**
   * Copies the segments.
   *
   * @param stepped whether a segment takes one endpoint
   * @param segments the segments
   * @param band the band
   */
  public QualityCurve {
    segments = List.copyOf(segments);
  }

  /**
   * Evaluates the curve at a quality. The first segment with both bounds whose upper bound is at
   * least the quality is chosen, or the last segment once reached with readable bounds; a step
   * takes its start, else its end; a linear segment and the band interpolate with a clamped {@code
   * t}.
   *
   * @param quality the ingredient quality
   * @return the value, or {@code null} for an unsupported range
   */
  @Nullable
  public Double valueAt(int quality) {
    if (segments.isEmpty()) {
      return band == null || !band.hasBounds() ? null : linear(band, quality);
    }
    for (int i = 0; i < segments.size(); i++) {
      CurveSegment segment = segments.get(i);
      if (!segment.hasBounds()) {
        continue;
      }
      if (bound(segment.b()) >= quality || i == segments.size() - 1) {
        return stepped ? step(segment) : linear(segment, quality);
      }
    }
    return null;
  }

  /**
   * Takes a step's value.
   *
   * @param segment the chosen segment
   * @return its start, else its end, or {@code null} when neither is stated
   */
  @Nullable
  private static Double step(@NotNull CurveSegment segment) {
    return segment.start() != null ? segment.start() : segment.end();
  }

  /**
   * Interpolates a segment with both bounds linearly.
   *
   * @param segment the segment
   * @param quality the ingredient quality
   * @return {@code start + (end - start) * t}, or {@code null} when an endpoint is unstated
   */
  @Nullable
  private static Double linear(@NotNull CurveSegment segment, int quality) {
    Double start = segment.start();
    Double end = segment.end();
    if (start == null || end == null) {
      return null;
    }
    double a = bound(segment.a());
    double b = bound(segment.b());
    double t = a == b ? 0.0d : Math.clamp((quality - a) / (b - a), 0.0d, 1.0d);
    return start + (end - start) * t;
  }

  /**
   * Reads a bound {@link CurveSegment#hasBounds()} has proved stated.
   *
   * @param bound the bound
   * @return its value
   */
  private static double bound(@Nullable Double bound) {
    if (bound == null) {
      throw new IllegalStateException("a chosen segment has both bounds");
    }
    return bound;
  }
}
