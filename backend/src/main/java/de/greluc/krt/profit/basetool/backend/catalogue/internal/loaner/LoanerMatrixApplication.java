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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * One time a kept revision of the loaner matrix was applied (REQ-HANGAR-031); the newest
 * application names the revision in force. An application is never changed or deleted.
 */
@Entity
@Table(name = "loaner_matrix_application")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanerMatrixApplication {

  /** Stable identity, generated on persist. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The revision applied. */
  @Column(name = "revision_id", nullable = false, updatable = false)
  private UUID revisionId;

  /** When it was applied. */
  @Column(name = "applied_at", nullable = false, updatable = false)
  private Instant appliedAt;

  /** How it came into force. */
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16, updatable = false)
  private LoanerApplyMode mode;

  /**
   * Starts an application.
   *
   * @param revisionId the revision applied
   * @param appliedAt when it was applied
   * @param mode how it came into force
   * @return the unsaved application
   */
  static @NotNull LoanerMatrixApplication of(
      @NotNull UUID revisionId, @NotNull Instant appliedAt, @NotNull LoanerApplyMode mode) {
    LoanerMatrixApplication application = new LoanerMatrixApplication();
    application.revisionId = revisionId;
    application.appliedAt = appliedAt;
    application.mode = mode;
    return application;
  }
}
