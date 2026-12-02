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

package de.greluc.krt.profit.basetool.frontend.joborder.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * The booked and usable order funds attributed to one Bank account.
 *
 * @param id the stable order-local holding
 * @param bankAccountId the account identity when independently visible in the Bank
 * @param bankAccountName the account's display name, under the same visibility as {@code
 *     bankAccountId}
 * @param amount the booked whole-aUEC balance attributed to this order
 * @param availableAmount the balance usable for new order operations
 * @param version the independent account holding revision
 */
@DtoMirror
public record JobOrderMoneyAccountHoldingView(
    UUID id,
    @Nullable UUID bankAccountId,
    @Nullable String bankAccountName,
    String amount,
    String availableAmount,
    long version) {}
