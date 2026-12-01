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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Write payload of the dialog „Loaner bearbeiten" (REQ-HANGAR-042): the two fields of a loaner its
 * holder edits; its type, unit and the absent name, insurance and origin are not part of it.
 *
 * @param locationId the loaner's location, or {@code null} for none
 * @param fitted whether the loaner is fitted
 * @param version the loaner's row version the caller last saw; required
 */
public record LoanerRequestDto(@Nullable UUID locationId, boolean fitted, @NotNull Long version) {}
