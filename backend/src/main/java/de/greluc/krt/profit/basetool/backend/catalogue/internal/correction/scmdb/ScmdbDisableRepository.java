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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and writes the disabled scmdb addresses. */
public interface ScmdbDisableRepository extends JpaRepository<ScmdbDisable, UUID> {

  /**
   * Lists every disable, oldest first.
   *
   * @return the disables
   */
  @NotNull
  List<ScmdbDisable> findAllByOrderByDisabledAtAscIdAsc();

  /**
   * Tells whether an address is disabled.
   *
   * @param kind the record's kind
   * @param recordGuid the record's GUID
   * @param fieldPath the field path
   * @return {@code true} when a disable names the address
   */
  boolean existsByKindAndRecordGuidAndFieldPath(
      @NotNull P4kKind kind, @NotNull UUID recordGuid, @NotNull String fieldPath);
}
