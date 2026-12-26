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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Validated configuration of the share codes (prefix {@code app.sharing}). A violation refuses to
 * start the context.
 *
 * @param lookupBudget how many codes a member may look up; see {@link LookupBudget}
 */
@Validated
@ConfigurationProperties("app.sharing")
public record SharingProperties(@DefaultValue @Valid @NotNull LookupBudget lookupBudget) {

  /**
   * The budget of lookups per member, found or not (REQ-TRADE-090).
   *
   * @param capacity the lookups within any span of the period's length, default 30
   * @param period after how long a lookup comes back, default one minute
   */
  public record LookupBudget(
      @DefaultValue("30") @Min(1) @Max(1000) int capacity,
      @DefaultValue("1m") @NotNull @DurationMin(seconds = 1) Duration period) {}
}
