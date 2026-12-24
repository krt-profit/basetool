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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.datajob;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** The last run of one data job; the next run replaces it. */
@Entity
@Immutable
@Table(name = "trade_route_data_job")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class DataJobRun {

  /** The job's name in the metrics. */
  @Id
  @Column(length = 64)
  private String job;

  /** When the run started. */
  @Column(name = "started_at", nullable = false)
  private Instant startedAt;

  /** When it ended. */
  @Column(name = "finished_at", nullable = false)
  private Instant finishedAt;

  /** Whether it failed. */
  @Column(nullable = false)
  private boolean failed;

  /** What it worked on; {@code 0} when it failed. */
  @Column(nullable = false)
  private long items;
}
