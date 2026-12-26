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
import lombok.With;
import org.jetbrains.annotations.Nullable;

/**
 * A friendly-fire override of a game faction (REQ-P4K-090): whether the faction tolerates fire from
 * a player it has the given reaction to.
 *
 * @param reaction the reaction the override applies to, or {@code null} for a value the Basetool
 *     does not know
 * @param allowFriendlyFire whether the faction tolerates the fire, or {@code null}
 * @param p4kValueOrigin the strictest origin of the override's values, or {@code null} while none
 *     is attested (REQ-P4K-085)
 */
@Embeddable
public record GameFactionFriendlyFire(
    @Column(name = "reaction", length = 32) @Enumerated(EnumType.STRING) @Nullable
        GameFactionReaction reaction,
    @Column(name = "allow_friendly_fire") @Nullable Boolean allowFriendlyFire,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
