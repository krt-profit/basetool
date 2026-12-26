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
 * A fixed currency reward of a {@link GameContract} (REQ-P4K-109).
 *
 * @param currency the currency, e.g. {@code UEC}
 * @param amount the amount
 * @param maxAmount the upper bound, {@code 0} for none
 * @param plusBonuses whether bonuses add to the amount
 * @param p4kValueOrigin the strictest origin of the reward's values (REQ-P4K-085)
 */
@Embeddable
public record GameContractFixedReward(
    @Column(name = "currency", length = 16) @Nullable String currency,
    @Column(name = "amount") @Nullable Long amount,
    @Column(name = "max_amount") @Nullable Long maxAmount,
    @Column(name = "plus_bonuses") @Nullable Boolean plusBonuses,
    @With @Enumerated(EnumType.STRING) @Column(name = "p4k_value_origin", length = 16) @Nullable
        P4kValueOrigin p4kValueOrigin) {}
