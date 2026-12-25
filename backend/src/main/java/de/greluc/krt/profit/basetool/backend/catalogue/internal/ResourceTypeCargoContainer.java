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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One default cargo container of a {@link ResourceType} (REQ-P4K-113): a container size slot and
 * the entity class the game spawns for it, named by its P4K GUID so an entity the Basetool lacks
 * keeps its slot.
 *
 * @param slot the size slot as the catalogue names it, e.g. {@code oneSCU}
 * @param entityClassGuid the P4K GUID of the entity class; {@code null} for a slot that names none
 * @param p4kValueOrigin the strictest origin of the slot and its entity link (REQ-P4K-085)
 */
@Embeddable
public record ResourceTypeCargoContainer(
    @Column(name = "slot", columnDefinition = "TEXT", nullable = false) @NotNull String slot,
    @Column(name = "entity_class_guid") @Nullable UUID entityClassGuid,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
