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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A ship type whose concept mark a committed P4K APPLY moved and no settlement has handled yet
 * (REQ-P4K-081, REQ-HANGAR-036). {@link P4kPendingConceptMarkRepository} writes it; {@link
 * P4kConceptMarks} settles it under the loaner-grants lock.
 */
@Entity
@Table(name = "p4k_concept_mark_pending")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class P4kPendingConceptMark {

  /** The ship type whose mark moved. */
  @Id
  @Column(name = "ship_type_id", nullable = false, updatable = false)
  private UUID shipTypeId;

  /** Whether the type held a P4K GUID before the earliest unsettled APPLY that moved it. */
  @Column(name = "held_p4k_guid", nullable = false, updatable = false)
  private boolean heldP4kGuid;

  /** Whether the pledge dataset listed the type before that APPLY (REQ-P4K-085). */
  @Column(name = "held_pledge_mark", nullable = false, updatable = false)
  private boolean heldPledgeMark;

  /** The run of that APPLY. */
  @Column(name = "run_id", nullable = false, updatable = false)
  private UUID runId;

  /** When the APPLY noted the mark. */
  @Column(name = "noted_at", nullable = false, updatable = false)
  private Instant notedAt;
}
