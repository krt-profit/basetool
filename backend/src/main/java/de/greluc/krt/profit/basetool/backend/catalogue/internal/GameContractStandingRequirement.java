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
 * A standing a {@link GameContract} requires or excludes (REQ-P4K-109).
 *
 * @param level the layer the requirement sits on, e.g. {@code contract}
 * @param exclude whether the requirement excludes the standings instead of requiring them
 * @param includePrerequisiteWhenSharing whether a shared contract checks the requirement too
 * @param factionReputationGuid the P4K GUID of the faction reputation
 * @param scopeGuid the P4K GUID of the reputation scope
 * @param minStandingGuid the P4K GUID of the lowest standing, or {@code null}
 * @param maxStandingGuid the P4K GUID of the highest standing, or {@code null}
 * @param p4kValueOrigin the strictest origin of the requirement's values (REQ-P4K-085)
 */
@Embeddable
public record GameContractStandingRequirement(
    @Column(name = "level", length = 32) @Nullable String level,
    @Column(name = "exclude") @Nullable Boolean exclude,
    @Column(name = "include_prerequisite_when_sharing") @Nullable
        Boolean includePrerequisiteWhenSharing,
    @Column(name = "faction_reputation_guid") @Nullable UUID factionReputationGuid,
    @Column(name = "scope_guid") @Nullable UUID scopeGuid,
    @Column(name = "min_standing_guid") @Nullable UUID minStandingGuid,
    @Column(name = "max_standing_guid") @Nullable UUID maxStandingGuid,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
