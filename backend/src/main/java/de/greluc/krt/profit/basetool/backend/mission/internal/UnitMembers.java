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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionCrew;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

/** Names the accounts behind a mission unit, guests left out. */
@UtilityClass
class UnitMembers {

  /** Names the owner of the unit's hangar ship and the members of its crew. */
  @NotNull
  static Stream<UUID> ownerAndCrewOf(@NotNull MissionUnit unit) {
    Stream<User> owner = Stream.ofNullable(unit.getShip()).map(Ship::getOwner);
    Stream<User> crew =
        unit.getCrew().stream()
            .map(MissionCrew::getParticipant)
            .map(participant -> participant.getUser());
    return Stream.concat(owner, crew).filter(Objects::nonNull).map(User::getId);
  }
}
