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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipmentFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapFactOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.LinkedPlaceRow;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds the equipment of a place by the source rules (REQ-MAP-016): the game's amenities lead, UEX
 * adds what they do not name, an admin's word on the loading dock beats both, and only a live
 * refinery terminal makes a refinery (REQ-REFINERY-020).
 */
final class MapPlaceEquipment {

  /** The equipment each amenity of the game stands for, by the amenity's English name. */
  private static final Map<String, Set<MapEquipment>> AMENITIES =
      Map.ofEntries(
          Map.entry("Buy Armor", Set.of(MapEquipment.ARMOR)),
          Map.entry("Buy Clothing", Set.of(MapEquipment.CLOTHING)),
          Map.entry("Buy Ship Items and Weapons", Set.of(MapEquipment.SHIP_ITEMS)),
          Map.entry("Buy Vehicles", Set.of(MapEquipment.VEHICLE_DEALER)),
          Map.entry("Buy Weapons", Set.of(MapEquipment.WEAPONS)),
          Map.entry(
              "Buy and Rent Vehicles",
              Set.of(MapEquipment.VEHICLE_DEALER, MapEquipment.VEHICLE_RENTAL)),
          Map.entry("Career Board - Academy of Sciences", Set.of(MapEquipment.ACADEMY_OF_SCIENCES)),
          Map.entry(
              "Career Board - Interstellar Transport Guild",
              Set.of(MapEquipment.INTERSTELLAR_TRANSPORT_GUILD)),
          Map.entry("Career Board - Mercenary Guild", Set.of(MapEquipment.MERCENARY_GUILD)),
          Map.entry(
              "Career Board - United Resource Workers",
              Set.of(MapEquipment.UNITED_RESOURCE_WORKERS)),
          Map.entry("Clinic", Set.of(MapEquipment.CLINIC)),
          Map.entry("Commodity Trading - Freight Elevator", Set.of(MapEquipment.FREIGHT_ELEVATOR)),
          Map.entry("Commodity Trading - Loading Dock", Set.of(MapEquipment.LOADING_DOCK)),
          Map.entry("Docking", Set.of(MapEquipment.DOCKING)),
          Map.entry("Food Court", Set.of(MapEquipment.FOOD_COURT)),
          Map.entry("Freight Elevator", Set.of(MapEquipment.FREIGHT_ELEVATOR)),
          Map.entry("Garage", Set.of(MapEquipment.GARAGE)),
          Map.entry("Hangar L", Set.of(MapEquipment.HANGAR_L)),
          Map.entry("Hangar M", Set.of(MapEquipment.HANGAR_M)),
          Map.entry("Hangar S", Set.of(MapEquipment.HANGAR_S)),
          Map.entry("Hangar XL", Set.of(MapEquipment.HANGAR_XL)),
          Map.entry("Hospital", Set.of(MapEquipment.HOSPITAL)),
          Map.entry("Landing Pad L", Set.of(MapEquipment.LANDING_PAD_L)),
          Map.entry("Landing Pad M", Set.of(MapEquipment.LANDING_PAD_M)),
          Map.entry("Landing Pad S", Set.of(MapEquipment.LANDING_PAD_S)),
          Map.entry("Landing Pad XL", Set.of(MapEquipment.LANDING_PAD_XL)),
          Map.entry("Notice Board", Set.of(MapEquipment.NOTICE_BOARD)),
          Map.entry("Refinery", Set.of()),
          Map.entry("Rent Vehicles", Set.of(MapEquipment.VEHICLE_RENTAL)),
          Map.entry("Special Event", Set.of(MapEquipment.SPECIAL_EVENT)),
          Map.entry("Vehicle Services", Set.of(MapEquipment.VEHICLE_SERVICES)));

  /** What UEX states about a place, besides its refinery. */
  private static final Map<MapEquipment, Predicate<LinkedPlaceRow>> UEX =
      new EnumMap<>(
          Map.of(
              MapEquipment.CLINIC, LinkedPlaceRow::getClinic,
              MapEquipment.REFUEL, LinkedPlaceRow::getRefuel,
              MapEquipment.REPAIR, LinkedPlaceRow::getRepair,
              MapEquipment.FREIGHT_ELEVATOR, LinkedPlaceRow::getFreightElevator,
              MapEquipment.LOADING_DOCK, LinkedPlaceRow::getLoadingDock));

  private MapPlaceEquipment() {}

  /**
   * Finds the equipment of a place.
   *
   * @param amenities the names of the game's amenities
   * @param links the UEX places linked to it; those UEX no longer has live add nothing
   * @return the equipment in the order of {@link MapEquipment}
   */
  @NotNull
  @Unmodifiable
  static List<MapEquipmentFact> of(
      @NotNull List<String> amenities, @NotNull List<LinkedPlaceRow> links) {
    List<LinkedPlaceRow> live = links.stream().filter(LinkedPlaceRow::getLive).toList();
    Map<MapEquipment, MapFactOrigin> origins = new EnumMap<>(MapEquipment.class);
    amenities.stream()
        .flatMap(amenity -> AMENITIES.getOrDefault(amenity, Set.of()).stream())
        .forEach(equipment -> origins.put(equipment, MapFactOrigin.GAME));
    UEX.forEach((equipment, states) -> {
      if (live.stream().anyMatch(states)) {
        origins.putIfAbsent(equipment, MapFactOrigin.UEX);
      }
    });
    if (live.stream().anyMatch(LinkedPlaceRow::getRefinery)) {
      origins.put(MapEquipment.REFINERY, MapFactOrigin.UEX);
    }
    List<LinkedPlaceRow> decided =
        live.stream().filter(LinkedPlaceRow::getLoadingDockOverridden).toList();
    if (decided.stream().anyMatch(LinkedPlaceRow::getLoadingDock)) {
      origins.put(MapEquipment.LOADING_DOCK, MapFactOrigin.ADMIN);
    } else if (!decided.isEmpty()) {
      origins.remove(MapEquipment.LOADING_DOCK);
    }
    return origins.entrySet().stream()
        .map(entry -> new MapEquipmentFact(entry.getKey(), entry.getValue()))
        .toList();
  }

  /**
   * Finds the amenities that no {@link MapEquipment} stands for.
   *
   * @param amenities the names of the game's amenities
   * @return their names, each once
   */
  @NotNull
  @Unmodifiable
  static List<String> withoutEquipment(@NotNull List<String> amenities) {
    return amenities.stream().filter(name -> !AMENITIES.containsKey(name)).distinct().toList();
  }
}
