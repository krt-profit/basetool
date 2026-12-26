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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * How long a statement of the serving backend waits for a lock (prefix {@code app.database.lock},
 * fed by {@code APP_DB_LOCK_TIMEOUT_MS}; REQ-DATA-009).
 *
 * @param timeout the longest single wait for a lock, a plain number read as milliseconds; 30
 *     seconds when unset. Less than a millisecond fails the startup, since PostgreSQL reads zero as
 *     no bound
 */
@Validated
@ConfigurationProperties(prefix = "app.database.lock")
public record DatabaseLockProperties(
    @DefaultValue("PT30S") @NotNull @DurationMin(millis = 1) Duration timeout) {}
