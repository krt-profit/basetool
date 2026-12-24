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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import org.jetbrains.annotations.Nullable;

/**
 * The values of an item a ship loadout adds up (REQ-P4K-119); each is {@code null} when the
 * catalogue lists no such component of the item.
 *
 * @param cargoGrid what the item holds as a cargo grid
 * @param missile what the item deals as a missile or torpedo
 * @param resourceOutput what the item's resource component generates
 * @param signature the signature of the item's resource component
 * @param flight the speed and rotation limits the item sets as a flight controller
 * @param pilotControl whether the pilot can fire the item's weapons
 * @param unstatedDraw the resources the item draws without a stated amount
 */
public record P4kItemLoadoutValues(
    @Nullable P4kComponentValue<CargoGridValues> cargoGrid,
    @Nullable P4kComponentValue<MissileValues> missile,
    @Nullable P4kComponentValue<ResourceOutputValues> resourceOutput,
    @Nullable P4kComponentValue<SignatureValues> signature,
    @Nullable P4kComponentValue<FlightValues> flight,
    @Nullable P4kComponentValue<PilotControlValues> pilotControl,
    @Nullable P4kComponentValue<UnstatedDrawValues> unstatedDraw) {

  /** The values of an item without any such component. */
  public static final P4kItemLoadoutValues NONE =
      new P4kItemLoadoutValues(null, null, null, null, null, null, null);
}
