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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import de.greluc.krt.profit.basetool.backend.platform.api.WithheldMentionOwners;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteMentionSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteRepository.RouteOwner;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Names the owner of a saved route whose note the person search found (REQ-TRADE-081). */
@Component
@RequiredArgsConstructor
class SavedRouteNoteOwners implements WithheldMentionOwners {

  private final SavedRouteRepository routes;

  @Override
  public @NotNull String table() {
    return TradeRouteMentionSource.SAVED_TABLE;
  }

  @Override
  public @NotNull Map<UUID, UUID> ownersOf(@NotNull Collection<UUID> rowIds) {
    return routes.findOwners(rowIds).stream()
        .collect(Collectors.toUnmodifiableMap(RouteOwner::routeId, RouteOwner::ownerId));
  }
}
