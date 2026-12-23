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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code StarmapSystemDto}: the map objects of one star system.
 *
 * @param id the star system
 * @param name its name
 * @param checksum a digest that changes with the name, the objects and the system's jump
 *     connections, and with nothing else
 * @param counts how many objects of each kind it holds
 * @param objects the objects
 */
@DtoMirror
public record StarmapSystemDto(
    UUID id,
    String name,
    String checksum,
    List<StarmapKindCountDto> counts,
    List<StarmapObjectDto> objects) {}
