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

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** The last run of each data job. */
interface DataJobRunRepository extends JpaRepository<DataJobRun, String> {

  /**
   * Stores a finished run in place of the job's one before.
   *
   * @param job the job's name in the metrics
   * @param startedAt when the run started
   * @param finishedAt when it ended
   * @param failed whether it failed
   * @param items what it worked on
   */
  @Transactional
  @Modifying(clearAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO trade_route_data_job (job, started_at, finished_at, failed, items)
          VALUES (:job, :startedAt, :finishedAt, :failed, :items)
          ON CONFLICT (job) DO UPDATE
            SET started_at = excluded.started_at, finished_at = excluded.finished_at,
                failed = excluded.failed, items = excluded.items
          """,
      nativeQuery = true)
  void finished(
      @Param("job") String job,
      @Param("startedAt") Instant startedAt,
      @Param("finishedAt") Instant finishedAt,
      @Param("failed") boolean failed,
      @Param("items") long items);
}
