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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.Nullable;

/**
 * A starmap object a {@link GameContract} names as a pickup or offering place (REQ-P4K-109), named
 * by its P4K GUID so a place the Basetool lacks keeps its entry.
 *
 * @param starmapObjectGuid the P4K GUID of the starmap object, matched against {@code
 *     starmap_object.p4k_uuid}
 * @param objectType the object's type, e.g. {@code Planet}
 * @param name the place's English name, a game text (REQ-P4K-033)
 * @param p4kValueOrigin the strictest origin of the place's values (REQ-P4K-085)
 */
@Embeddable
public record GameContractPlace(
    @Column(name = "starmap_object_guid") @Nullable UUID starmapObjectGuid,
    @Column(name = "object_type", length = 64) @Nullable String objectType,
    @Column(name = "name", columnDefinition = "TEXT") @Nullable @GameText String name,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
