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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;

/**
 * One default cargo container of a catalogue resource type (REQ-P4K-113): the container size slot
 * and the entity class the game spawns for it.
 *
 * @param slot the size slot, e.g. {@code oneSCU}; the absent value when the catalogue states none
 * @param entityClassGuid the GUID of the entity class, also when the catalogue lacks the entity;
 *     the absent value for a slot that names none
 * @param origin the strictest origin of the container's cells, so a slot the catalogue states
 *     without an entity class keeps the origin of that statement (REQ-P4K-085)
 */
public record P4kResourceTypeCargoContainer(
    @NotNull P4kSourced<String> slot,
    @NotNull P4kSourced<String> entityClassGuid,
    @NotNull P4kValueOrigin origin) {}
