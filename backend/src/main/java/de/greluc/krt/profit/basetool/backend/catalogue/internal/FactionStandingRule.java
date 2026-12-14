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

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A threshold of a faction reputation (REQ-P4K-089): the standing of a scope from which the faction
 * turns hostile, or from which it counts a player as allied. Hibernate reads a rule whose three
 * columns are all {@code null} as no rule.
 *
 * @param sourceType the game's source of the reputation the rule reads, e.g. {@code Player}
 * @param scopeId the {@link ReputationScope} id, or {@code null} when the catalogue does not list
 *     the scope
 * @param standingId the {@link ReputationStanding} id, or {@code null} when the catalogue does not
 *     list the standing
 */
@Embeddable
public record FactionStandingRule(
    @Column(name = "source_type") @Nullable String sourceType,
    @Column(name = "scope_id") @Nullable UUID scopeId,
    @Column(name = "standing_id") @Nullable UUID standingId) {}
