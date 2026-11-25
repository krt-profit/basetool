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
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persists the rows of the kept loaner matrix revisions. */
public interface LoanerMatrixRowRepository extends JpaRepository<LoanerMatrixRow, UUID> {

  /**
   * Reads one revision's rows with their loaner texts in table order.
   *
   * @param revisionId the revision
   * @return the rows in table order
   */
  @EntityGraph(attributePaths = "loanerTexts")
  List<LoanerMatrixRow> findByRevisionIdOrderByPosition(UUID revisionId);
}
