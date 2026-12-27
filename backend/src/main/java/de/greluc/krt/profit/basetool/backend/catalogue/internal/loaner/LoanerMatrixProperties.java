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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptSchedule;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration properties under {@code krt.loaner-matrix.*}: the RSI article the loaner matrix is
 * read from and the weekly schedule of the read (REQ-HANGAR-021, REQ-HANGAR-024).
 *
 * @param articleId the Zendesk id of the RSI Knowledge Base article "Loaner Ship Matrix", digits
 *     only
 * @param interval the time from one read attempt to the next, at least one hour
 * @param spread the largest random shift of the next read, either way, shorter than half the
 *     interval
 * @param schedulerEnabled whether the scheduled read runs; "read now" works either way
 */
@Validated
@ConfigurationProperties(prefix = "krt.loaner-matrix")
public record LoanerMatrixProperties(
    @DefaultValue("360003093114") @NotNull @Pattern(regexp = "\\d{1,20}") String articleId,
    @DefaultValue("P7D") @NotNull @DurationMin(hours = 1) Duration interval,
    @DefaultValue("PT12H") @NotNull @DurationMin(seconds = 0) Duration spread,
    @DefaultValue("true") @NotNull Boolean schedulerEnabled) {

  /**
   * Whether the spread keeps the next read after the attempt it is placed from.
   *
   * @return {@code true} when twice the spread is shorter than the interval
   */
  @AssertTrue(message = "krt.loaner-matrix.spread must be shorter than half the interval")
  public boolean isSpreadWithinInterval() {
    return AttemptSchedule.spreadFits(interval, spread);
  }
}
