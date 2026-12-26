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
 * Reputation a {@link GameContract} grants (REQ-P4K-109), named by the P4K GUIDs of the faction
 * reputation and the scope.
 *
 * @param factionReputationGuid the P4K GUID of the faction reputation
 * @param scopeGuid the P4K GUID of the reputation scope
 * @param amount the amount, or {@code null} when the catalogue states none
 * @param p4kValueOrigin the strictest origin of the gain's values (REQ-P4K-085)
 */
@Embeddable
public record GameContractReputationGain(
    @Column(name = "faction_reputation_guid") @Nullable UUID factionReputationGuid,
    @Column(name = "scope_guid") @Nullable UUID scopeGuid,
    @Column(name = "amount") @Nullable Long amount,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
