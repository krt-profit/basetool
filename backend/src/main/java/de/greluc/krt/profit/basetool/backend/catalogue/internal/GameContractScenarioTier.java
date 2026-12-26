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
import java.util.List;
import java.util.UUID;
import lombok.With;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One reward tier of a {@link GameContractScenario} (REQ-P4K-109), flattened with the faction and
 * the progression it belongs to; the indices keep the catalogue's nesting.
 *
 * @param factionIndex the position of the faction in the scenario
 * @param factionGuid the P4K GUID of the faction
 * @param factionReputationGuid the P4K GUID of the faction reputation
 * @param pointsAsPercent whether the faction's points count as a percentage
 * @param progressionIndex the position of the progression in the faction
 * @param completionType how progress is counted, e.g. {@code CompletionType_GlobalProgression}
 * @param minMultiplierThreshold the lowest multiplier that counts
 * @param tierIndex the position of the tier in the progression
 * @param minPoints the points the tier needs
 * @param globalPointsMultiplier the multiplier of the global points
 * @param badgeToAward the badge the tier awards, {@code None} for none
 * @param blueprintPoolGuids the P4K GUIDs of the blueprint pools the tier rewards from, in the
 *     catalogue's order
 * @param p4kValueOrigin the strictest origin of the tier's values and those of its faction and
 *     progression (REQ-P4K-085)
 */
@Embeddable
public record GameContractScenarioTier(
    @Column(name = "faction_index", nullable = false) int factionIndex,
    @Column(name = "faction_guid") @Nullable UUID factionGuid,
    @Column(name = "faction_reputation_guid") @Nullable UUID factionReputationGuid,
    @Column(name = "points_as_percent") @Nullable Boolean pointsAsPercent,
    @Column(name = "progression_index", nullable = false) int progressionIndex,
    @Column(name = "completion_type", length = 64) @Nullable String completionType,
    @Column(name = "min_multiplier_threshold") @Nullable Double minMultiplierThreshold,
    @Column(name = "tier_index", nullable = false) int tierIndex,
    @Column(name = "min_points") @Nullable Long minPoints,
    @Column(name = "global_points_multiplier") @Nullable Long globalPointsMultiplier,
    @Column(name = "badge_to_award", length = 128) @Nullable String badgeToAward,
    @JdbcTypeCode(SqlTypes.ARRAY)
        @Column(name = "blueprint_pool_guids", columnDefinition = "uuid[]", nullable = false)
        @NotNull
        List<UUID> blueprintPoolGuids,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
