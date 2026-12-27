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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A place that trades a commodity or sells an item (REQ-MAP-024).
 *
 * @param placeId the starmap object
 * @param terminalKind the kind of the shown terminal that trades it there, or {@code null} for a
 *     shop without one
 * @param price the price in aUEC the offer counts with, or {@code null} when it is unknown: a
 *     commodity's expected price (REQ-DATA-030), an item's last reported price
 * @param lastPrice the last reported price in aUEC, or {@code null} when it is unknown
 * @param reportedAt when UEX's data was reported, or {@code null} when unknown
 */
public record MapOffer(
    @NotNull UUID placeId,
    @Nullable MapTerminalKind terminalKind,
    @Nullable BigDecimal price,
    @Nullable BigDecimal lastPrice,
    @Nullable Instant reportedAt) {}
