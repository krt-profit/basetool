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
 * A blueprint pool a {@link GameContract} rewards from (REQ-P4K-109), named by its P4K GUID so a
 * pool the Basetool lacks keeps its reward.
 *
 * @param poolGuid the P4K GUID of the pool, matched against {@code blueprint_pool.p4k_uuid}
 * @param source what the reward belongs to, e.g. {@code result}
 * @param chance the chance of the reward, or {@code null} when the catalogue states none
 * @param p4kValueOrigin the strictest origin of the reward's values (REQ-P4K-085)
 */
@Embeddable
public record GameContractBlueprintReward(
    @Column(name = "pool_guid") @Nullable UUID poolGuid,
    @Column(name = "source", length = 64) @Nullable String source,
    @Column(name = "chance") @Nullable Double chance,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
