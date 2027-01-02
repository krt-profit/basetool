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

package de.greluc.krt.profit.basetool.backend.travel.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The SPI the hangar implements (ADR-0481), so a module below it can let a member fly one of their
 * own ships.
 */
public interface MemberShips {

  /**
   * Lists the ships of a member. A loaner they hid is left out.
   *
   * @param memberId the member
   * @return their ships in no particular order
   */
  @NotNull
  List<MemberShip> shipsOf(@NotNull UUID memberId);

  /**
   * Finds a single entry of {@link #shipsOf}.
   *
   * @param shipId the stored ship
   * @param memberId the member
   * @return the ship, empty for an absent, hidden or foreign ship
   */
  @NotNull
  Optional<MemberShip> findShown(@NotNull UUID shipId, @NotNull UUID memberId);

  /**
   * Finds a ship of a member.
   *
   * @param shipId the stored ship
   * @param memberId the member
   * @return the ship, empty when there is none or another member owns it
   */
  @NotNull
  Optional<MemberShip> find(@NotNull UUID shipId, @NotNull UUID memberId);
}
