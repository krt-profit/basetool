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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.kernel.RequestSets;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What an edit works on (REQ-TRADE-050). With a base only what changes is given; without one, as
 * after the base has expired, the request and the stops are required.
 *
 * @param base the route to start from, or {@code null} without one
 * @param request the changed request, or {@code null} for the base's working request
 * @param stops every stop in flying order without a round trip's return, or {@code null} for the
 *     base's
 * @param marks everything the member found sold out or unwanted on the route, or {@code null} for
 *     what the base has at the stops that stay
 * @param removedTerminalIds every terminal that stays off the route when better stops are searched,
 *     or {@code null} for the base's; what this edit takes off joins them, and a stop or a terminal
 *     the request names leaves them (REQ-TRADE-063)
 */
public record RouteEdit(
    @Nullable @Valid RouteBase base,
    @Nullable @Valid RouteRequest request,
    @Nullable @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED)
        List<@NotNull @Valid RouteEditStop> stops,
    @Nullable @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED)
        List<@NotNull @Valid RouteMark> marks,
    @Nullable @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED)
        Set<@NotNull UUID> removedTerminalIds) {

  /** Copies the lists; a {@code null} element survives, so the validation can refuse it. */
  public RouteEdit {
    stops = stops == null ? null : Collections.unmodifiableList(new ArrayList<>(stops));
    marks = marks == null ? null : Collections.unmodifiableList(new ArrayList<>(marks));
    removedTerminalIds =
        removedTerminalIds == null ? null : RequestSets.copyOr(removedTerminalIds, Set.of());
  }

  /**
   * Whether the edit says what it works on.
   *
   * @return {@code true} with a base, or with a request and its stops
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "Without a base an edit needs the request and the stops")
  public boolean isComplete() {
    return base != null || (request != null && stops != null);
  }
}
