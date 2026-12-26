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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.AssignedShip;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.MissionCircleShips;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the loadouts of the ships in a mission for its circle (REQ-LOADOUT-033, REQ-MISSION-039).
 * The mission module decides who belongs to the circle.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MissionLoadoutService {

  private final MissionCircleShips circle;
  private final KeyValuesReader keyValues;
  private final CircleLoadoutReader loadouts;
  private final LoadoutRepository stored;
  private final ShipRepository ships;

  /**
   * Refuses a caller outside the circle.
   *
   * @param missionId the mission
   * @throws NotFoundException when the caller does not belong to the circle of an open mission
   */
  public void requireReader(@NotNull UUID missionId) {
    circle.requireReader(missionId);
  }

  /**
   * Lists a mission's ships with the key values of their loadouts.
   *
   * @param missionId the mission
   * @return one entry per unit with a ship, by unit name
   * @throws NotFoundException when the caller does not belong to the circle of an open mission
   */
  public @NotNull @Unmodifiable List<MissionShipLoadoutDto> of(@NotNull UUID missionId) {
    List<AssignedShip> assigned = circle.shipsOf(missionId);
    Map<FlownShip, ShipKeyValuesDto> lines = linesOf(assigned);
    Map<UUID, List<ChoosableLoadoutDto>> choosable = choosableOf(assigned);
    return assigned.stream()
        .map(ship -> {
          ShipKeyValuesDto line = ship.choice() == null ? null : lines.get(FlownShip.of(ship));
          return new MissionShipLoadoutDto(
              ship.unitId(),
              ship.unitName(),
              ship.shipTypeName(),
              line,
              line == null || ship.own() == null
                  ? null
                  : new OwnShipChoiceDto(
                      ship.own().loadoutId(),
                      ship.own().version(),
                      choosable.getOrDefault(ship.shipId(), List.of())));
        })
        .toList();
  }

  /**
   * Reads the loadout of a unit's ship.
   *
   * @param missionId the mission
   * @param unitId the unit
   * @return the loadout without what is private
   * @throws NotFoundException when the caller does not belong to the circle of an open mission, the
   *     unit shows no ship, or its type carries no loadouts
   */
  public @NotNull CircleLoadoutDto read(@NotNull UUID missionId, @NotNull UUID unitId) {
    AssignedShip assigned =
        Entities.require(
            circle.shipsOf(missionId).stream()
                .filter(ship -> unitId.equals(ship.unitId()) && ship.choice() != null)
                .findFirst(),
            LoadoutShips.SHIP_NOT_FOUND);
    return loadouts.read(
        Entities.require(ships.findById(assigned.shipId()), LoadoutShips.SHIP_NOT_FOUND),
        Objects.requireNonNull(assigned.choice()));
  }

  private @NotNull Map<FlownShip, ShipKeyValuesDto> linesOf(@NotNull List<AssignedShip> assigned) {
    Map<FlownShip, ShipKeyValuesDto> lines = new HashMap<>();
    for (Map<UUID, LoadoutChoice> choices : oneChoicePerShip(assigned)) {
      for (ShipKeyValuesDto line : keyValues.of(choices)) {
        lines.put(
            new FlownShip(line.shipId(), Objects.requireNonNull(choices.get(line.shipId()))), line);
      }
    }
    return lines;
  }

  private @NotNull Map<UUID, List<ChoosableLoadoutDto>> choosableOf(
      @NotNull List<AssignedShip> assigned) {
    Set<UUID> own =
        assigned.stream()
            .filter(ship -> ship.own() != null)
            .map(AssignedShip::shipId)
            .collect(Collectors.toSet());
    return own.isEmpty()
        ? new HashMap<>()
        : stored.findChoosableOf(own).stream()
            .collect(Collectors.groupingBy(ChoosableLoadoutDto::shipId));
  }

  /**
   * Splits the ships into as few groups as possible in which each ship flies with one loadout only,
   * since two units may carry the same ship with different choices.
   */
  private static @NotNull List<Map<UUID, LoadoutChoice>> oneChoicePerShip(
      @NotNull List<AssignedShip> assigned) {
    List<Map<UUID, LoadoutChoice>> groups = new ArrayList<>();
    for (AssignedShip ship : assigned) {
      LoadoutChoice choice = ship.choice();
      if (choice == null) {
        continue;
      }
      groups.stream()
          .filter(group -> choice.equals(group.getOrDefault(ship.shipId(), choice)))
          .findFirst()
          .orElseGet(() -> {
            Map<UUID, LoadoutChoice> group = new HashMap<>();
            groups.add(group);
            return group;
          })
          .put(ship.shipId(), choice);
    }
    return groups;
  }

  /** A ship with the loadout it flies with. */
  private record FlownShip(@NotNull UUID shipId, @NotNull LoadoutChoice choice) {

    private static @NotNull FlownShip of(@NotNull AssignedShip ship) {
      return new FlownShip(ship.shipId(), Objects.requireNonNull(ship.choice()));
    }
  }
}
