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
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.Nullable;

/**
 * One slot of a {@link BlueprintPool} (REQ-P4K-106): a blueprint a contract may reward, named by
 * its P4K GUID so a blueprint the Basetool lacks keeps its slot.
 *
 * @param blueprintGuid the P4K GUID of the blueprint, matched against {@code blueprint.p4k_uuid};
 *     {@code null} for a slot that names none
 * @param weight the slot's weight in the draw, or {@code null} when the catalogue states none
 * @param p4kValueOrigin the stricter origin of the blueprint link and the weight (REQ-P4K-085)
 */
@Embeddable
public record BlueprintPoolSlot(
    @Column(name = "blueprint_guid") @Nullable UUID blueprintGuid,
    @Column(name = "weight") @Nullable Double weight,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
