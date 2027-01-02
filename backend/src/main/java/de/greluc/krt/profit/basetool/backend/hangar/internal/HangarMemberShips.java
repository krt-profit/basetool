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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShips;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Tells the travel model which ships of the hangar a member owns. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class HangarMemberShips implements MemberShips {

  private final ShipRepository ships;
  private final ShownMemberShipRepository shown;

  @NotNull
  @Override
  public List<MemberShip> shipsOf(@NotNull UUID memberId) {
    return List.copyOf(shown.findByOwner(memberId));
  }

  @NotNull
  @Override
  public Optional<MemberShip> findShown(@NotNull UUID shipId, @NotNull UUID memberId) {
    return shown.findByShipAndOwner(shipId, memberId);
  }

  @NotNull
  @Override
  public Optional<MemberShip> find(@NotNull UUID shipId, @NotNull UUID memberId) {
    return ships
        .findById(shipId)
        .filter(ship -> ship.getOwner().getId().equals(memberId))
        .map(HangarMemberShips::ownShip);
  }

  @NotNull
  private static MemberShip ownShip(@NotNull Ship ship) {
    return new MemberShip(ship.getId(), ship.getShipType().getId(), ship.getName());
  }
}
