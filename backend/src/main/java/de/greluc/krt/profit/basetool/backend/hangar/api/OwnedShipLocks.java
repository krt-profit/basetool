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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.repository.query.Param;

/** The locks on all ships of an account; a part of {@link ShipRepository}. */
public interface OwnedShipLocks {

  /**
   * Locks every ship of some members in ascending id order, for an account merge or deletion that
   * moves or deletes them after it locked rows that stand behind the ships (REQ-SEC-046).
   *
   * @param owners the members, at least one
   * @return the ids of their ships, loaners included, locked for this transaction
   */
  @NativeQuery("SELECT id FROM ship WHERE owner_id IN (:owners) ORDER BY id FOR UPDATE")
  @NotNull
  List<UUID> lockIdsOwnedBy(@NotNull @Param("owners") Collection<UUID> owners);
}
