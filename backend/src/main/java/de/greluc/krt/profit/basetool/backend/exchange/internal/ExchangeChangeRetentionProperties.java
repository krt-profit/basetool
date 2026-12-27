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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * How long the exchange change feed keeps its entries, and so its tombstones (REQ-XCH-013), and how
 * long a write is kept under its idempotency key (REQ-XCH-045).
 *
 * @param enabled whether the nightly purge runs
 * @param maxAge how long an entry is kept
 * @param keyedWriteMaxAge how long a write is kept under its idempotency key
 */
@Validated
@ConfigurationProperties(prefix = "app.exchange.change-retention")
public record ExchangeChangeRetentionProperties(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("P90D") @NotNull Duration maxAge,
    @DefaultValue("P7D") @NotNull Duration keyedWriteMaxAge) {}
