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

import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Checks at startup that the client of the shared Redis gives up on a Redis that does not answer,
 * before the threads of the requests are used up. Spring Boot applies the same settings.
 *
 * @param timeout how long a command may take
 * @param connectTimeout how long opening a connection may take
 */
@Validated
@ConfigurationProperties(prefix = "spring.data.redis")
public record RedisClientLimits(
    @jakarta.validation.constraints.NotNull
        @DurationMin(millis = RedisClientLimits.LEAST_MILLIS)
        @DurationMax(seconds = RedisClientLimits.MOST_SECONDS)
        Duration timeout,
    @jakarta.validation.constraints.NotNull
        @DurationMin(millis = RedisClientLimits.LEAST_MILLIS)
        @DurationMax(seconds = RedisClientLimits.MOST_SECONDS)
        Duration connectTimeout) {

  static final long LEAST_MILLIS = 100;
  static final long MOST_SECONDS = 10;
}
