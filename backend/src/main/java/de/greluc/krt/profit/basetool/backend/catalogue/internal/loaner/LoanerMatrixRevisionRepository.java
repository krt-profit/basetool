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

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Persists the kept revisions of the RSI loaner article. */
public interface LoanerMatrixRevisionRepository extends JpaRepository<LoanerMatrixRevision, UUID> {

  /**
   * Reads the revision a read compares against: the one first read last.
   *
   * @return the newest revision, or empty before the first kept read
   */
  Optional<LoanerMatrixRevision> findFirstByOrderByFirstReadAtDesc();

  /**
   * Lists revisions newest first without their raw bodies.
   *
   * @param pageable bounds the list
   * @return the revisions' list data, newest first
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner"
          + ".LoanerMatrixRevisionDto(r.id, r.stamp, r.articleUpdatedAt, r.firstReadAt,"
          + " r.lastReadAt, r.rowCount) FROM LoanerMatrixRevision r ORDER BY r.firstReadAt DESC")
  List<LoanerMatrixRevisionDto> findSummaries(Pageable pageable);
}
