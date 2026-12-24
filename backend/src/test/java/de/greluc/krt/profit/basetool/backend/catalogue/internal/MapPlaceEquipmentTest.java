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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipmentFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapFactOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.LinkedPlaceRow;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Which source leads for the equipment of a place (REQ-MAP-016). */
class MapPlaceEquipmentTest {

  private static final String ELEVATOR = "Commodity Trading - Freight Elevator";
  private static final String DOCK = "Commodity Trading - Loading Dock";

  @Test
  @DisplayName("a clinic only UEX names and an elevator only the game names both show")
  void eachSourceAddsWhatTheOtherLacks() {
    assertThat(
            MapPlaceEquipment.of(
                List.of(ELEVATOR), List.of(link(row -> when(row.getClinic()).thenReturn(true)))))
        .containsExactly(
            new MapEquipmentFact(MapEquipment.CLINIC, MapFactOrigin.UEX),
            new MapEquipmentFact(MapEquipment.FREIGHT_ELEVATOR, MapFactOrigin.GAME));
  }

  @Test
  @DisplayName("the game leads where both name the same")
  void theGameLeads() {
    assertThat(
            MapPlaceEquipment.of(
                List.of("Clinic"), List.of(link(row -> when(row.getClinic()).thenReturn(true)))))
        .containsExactly(new MapEquipmentFact(MapEquipment.CLINIC, MapFactOrigin.GAME));
  }

  @Test
  @DisplayName("a refinery is one with a live refinery terminal only")
  void theGameMakesNoRefinery() {
    assertThat(MapPlaceEquipment.of(List.of("Refinery"), List.of(link(_ -> {})))).isEmpty();
    assertThat(MapPlaceEquipment.withoutEquipment(List.of("Refinery"))).isEmpty();
    assertThat(
            MapPlaceEquipment.of(
                List.of(), List.of(link(row -> when(row.getRefinery()).thenReturn(true)))))
        .containsExactly(new MapEquipmentFact(MapEquipment.REFINERY, MapFactOrigin.UEX));
  }

  @Test
  @DisplayName("an admin's word on the loading dock beats the game and UEX")
  void anAdminDecidesAboutTheLoadingDock() {
    LinkedPlaceRow without = link(row -> when(row.getLoadingDockOverridden()).thenReturn(true));
    LinkedPlaceRow with =
        link(row -> {
          when(row.getLoadingDockOverridden()).thenReturn(true);
          when(row.getLoadingDock()).thenReturn(true);
        });

    assertThat(MapPlaceEquipment.of(List.of(DOCK), List.of(without))).isEmpty();
    assertThat(MapPlaceEquipment.of(List.of(DOCK), List.of(with)))
        .containsExactly(new MapEquipmentFact(MapEquipment.LOADING_DOCK, MapFactOrigin.ADMIN));
    assertThat(MapPlaceEquipment.of(List.of(DOCK), List.of()))
        .containsExactly(new MapEquipmentFact(MapEquipment.LOADING_DOCK, MapFactOrigin.GAME));
  }

  @Test
  @DisplayName("a place UEX no longer has live keeps what the game lists")
  void aPlaceThatIsNotLiveKeepsTheAmenities() {
    LinkedPlaceRow closed =
        link(row -> {
          when(row.getLive()).thenReturn(false);
          when(row.getRepair()).thenReturn(true);
        });

    assertThat(MapPlaceEquipment.of(List.of("Hospital"), List.of(closed)))
        .containsExactly(new MapEquipmentFact(MapEquipment.HOSPITAL, MapFactOrigin.GAME));
  }

  @Test
  @DisplayName(
      "one amenity can stand for two pieces of equipment, and an unknown one keeps its name")
  void amenitiesAreRead() {
    List<String> amenities = List.of("Buy and Rent Vehicles", "Zoo", "Zoo");

    assertThat(MapPlaceEquipment.of(amenities, List.of()))
        .extracting(MapEquipmentFact::equipment)
        .containsExactly(MapEquipment.VEHICLE_DEALER, MapEquipment.VEHICLE_RENTAL);
    assertThat(MapPlaceEquipment.withoutEquipment(amenities)).containsExactly("Zoo");
  }

  private static LinkedPlaceRow link(Consumer<LinkedPlaceRow> states) {
    LinkedPlaceRow row = mock(LinkedPlaceRow.class);
    when(row.getLive()).thenReturn(true);
    states.accept(row);
    return row;
  }
}
