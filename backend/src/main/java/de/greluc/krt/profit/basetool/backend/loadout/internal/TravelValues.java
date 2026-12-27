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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Lists the stored flight, quantum and signature values of a loadout (REQ-LCALC-003). */
final class TravelValues {

  /** The limits of a flight controller the catalogue states nothing about. */
  private static final FlightValues UNKNOWN_FLIGHT =
      new FlightValues(null, null, null, null, null, null, null);

  private TravelValues() {}

  /**
   * Lists the values.
   *
   * @param parts the mounted parts
   * @return the flight controllers, quantum drives and signatures in game order of their slots
   */
  static @NotNull LoadoutTravelDto of(@NotNull List<CountedPart> parts) {
    return new LoadoutTravelDto(
        parts.stream()
            .filter(part -> part.kind() == LoadoutSlotKind.FLIGHT_CONTROLLER)
            .map(TravelValues::flight)
            .toList(),
        parts.stream()
            .filter(part -> part.kind() == LoadoutSlotKind.QUANTUM_DRIVE)
            .map(TravelValues::quantumDrive)
            .toList(),
        parts.stream()
            .filter(part -> part.values().signature() != null)
            .map(part -> new LoadoutSignatureDto(part.named(), part.values().signature()))
            .toList());
  }

  private static @NotNull LoadoutFlightDto flight(@NotNull CountedPart part) {
    FlightValues stored = part.values().flight() == null ? UNKNOWN_FLIGHT : part.values().flight();
    return new LoadoutFlightDto(
        part.named(),
        stored.scmSpeed(),
        stored.maxSpeed(),
        stored.boostSpeedForward(),
        stored.boostSpeedBackward(),
        stored.angularVelocityX(),
        stored.angularVelocityZ(),
        stored.angularVelocityY());
  }

  private static @NotNull LoadoutQuantumDriveDto quantumDrive(@NotNull CountedPart part) {
    return new LoadoutQuantumDriveDto(
        part.named(),
        part.stat(BlueprintStatProperty.QUANTUM_SPEED).value(),
        part.values().facts().get(GameItemFact.QUANTUM_SPOOL_UP_TIME),
        part.values().facts().get(GameItemFact.QUANTUM_COOLDOWN_TIME));
  }
}
