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
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Persists the applications of the loaner matrix's kept revisions (REQ-HANGAR-031). */
public interface LoanerMatrixApplicationRepository
    extends JpaRepository<LoanerMatrixApplication, UUID> {

  /**
   * Reads the newest application, which names the revision in force.
   *
   * @return the newest application, or empty before the first
   */
  Optional<LoanerMatrixApplication> findFirstByOrderByAppliedAtDesc();

  /**
   * Reads the newest application of every revision ever applied.
   *
   * @return one application per applied revision
   */
  @Query(
      "SELECT a FROM LoanerMatrixApplication a WHERE a.appliedAt ="
          + " (SELECT max(b.appliedAt) FROM LoanerMatrixApplication b"
          + " WHERE b.revisionId = a.revisionId)")
  List<LoanerMatrixApplication> findLatestPerRevision();

  /**
   * Tells whether a revision was ever applied.
   *
   * @param revisionId the revision
   * @return {@code true} when an application names it
   */
  boolean existsByRevisionId(UUID revisionId);
}
