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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.FlightValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The optional components that each have at most one row per catalogue item.
 *
 * @param itemId the catalogue item
 * @param cargoGrid the cargo capacity, or {@code null}
 * @param missile the missile or torpedo damage, or {@code null}
 * @param output the resources generated, or {@code null}
 * @param signature the item's signature, or {@code null}
 * @param flight the flight limits, or {@code null}
 * @param unstatedDraw the resources drawn without a stated amount, or {@code null}
 * @param pilotControl whether the pilot can fire the turret, or {@code null}
 */
public record LoadoutComponentRow(
    @NotNull UUID itemId,
    @Nullable CargoGridValues cargoGrid,
    @Nullable MissileValues missile,
    @Nullable ResourceOutputValues output,
    @Nullable SignatureValues signature,
    @Nullable FlightValues flight,
    @Nullable UnstatedDrawValues unstatedDraw,
    @Nullable PilotControlValues pilotControl) {}
