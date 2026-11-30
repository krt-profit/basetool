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

package de.greluc.krt.profit.basetool.backend.refinery.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefiningMethod;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import org.jetbrains.annotations.Nullable;

/**
 * The values a refinery-order update writes, as {@link
 * RefineryOrderService#updateRefineryOrderParts} applies them to the locked order
 * (REQ-REFINERY-029).
 *
 * <p>Which of them are applied is decided by the request's parts; the references are shallow and
 * resolved by the service.
 *
 * <dl>
 *   <dt>{@code location}
 *   <dd>the refinery location, or {@code null} to keep the current one
 *   <dt>{@code missionId}
 *   <dd>the mission to link, or {@code null} to unlink unless {@code missionReferenceWithoutId} is
 *       set
 *   <dt>{@code missionReferenceWithoutId}
 *   <dd>whether the request named a mission without an id, which leaves the current link as it is
 *   <dt>{@code startedAt}
 *   <dd>the run's start, or {@code null} for now
 *   <dt>{@code durationMinutes}
 *   <dd>the run's duration in minutes
 *   <dt>{@code expenses}
 *   <dd>the refining expenses
 *   <dt>{@code otherExpenses}
 *   <dd>further expenses
 *   <dt>{@code oreSales}
 *   <dd>the ore sales
 *   <dt>{@code refiningMethod}
 *   <dd>the refining method; {@code null} clears it, one without an id keeps the current one
 *   <dt>{@code status}
 *   <dd>the new status, or {@code null} to keep the current one
 *   <dt>{@code goods}
 *   <dd>every good the order holds afterwards, transient with id-only material references, or
 *       {@code null} when the update supplies no goods and the held goods stay as they are
 *   <dt>{@code gameDataVersion}
 *   <dd>the echoed game-data counter
 *   <dt>{@code financesVersion}
 *   <dd>the echoed finances counter
 * </dl>
 */
@Builder
public record RefineryOrderUpdate(
    @Nullable Location location,
    @Nullable UUID missionId,
    boolean missionReferenceWithoutId,
    @Nullable Instant startedAt,
    @Nullable Long durationMinutes,
    @Nullable Double expenses,
    @Nullable Double otherExpenses,
    @Nullable Double oreSales,
    @Nullable RefiningMethod refiningMethod,
    @Nullable RefineryOrderStatus status,
    @Nullable List<RefineryGood> goods,
    @Nullable Long gameDataVersion,
    @Nullable Long financesVersion) {

  /** Copies the goods so the update cannot be changed through the caller's list. */
  public RefineryOrderUpdate {
    goods = goods == null ? null : List.copyOf(goods);
  }
}
