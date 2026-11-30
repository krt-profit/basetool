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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.Nullable;

/**
 * A member's mark that hides their loaner of one ship type (REQ-HANGAR-044), the only source of the
 * mark. It is keyed by member and type, not by the loaner's row, so it outlives the loaner leaving
 * and returning; {@link LoanerHideMarkRepository} writes it, and the readers filter loaner rows
 * through {@link de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository#HIDDEN_LOANER}.
 */
@Entity
@Table(name = "hangar_loaner_hidden")
@IdClass(LoanerHideMark.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanerHideMark {

  /** The member who hid the loaner type. */
  @Id
  @Column(name = "owner_id", nullable = false, updatable = false)
  private UUID ownerId;

  /** The hidden loaner type. */
  @Id
  @Column(name = "ship_type_id", nullable = false, updatable = false)
  private UUID shipTypeId;

  /** When the type was hidden. */
  @Column(name = "hidden_at", nullable = false, updatable = false)
  private Instant hiddenAt;

  /** The composite key: one mark per member and loaner type. */
  @Getter
  @NoArgsConstructor
  @AllArgsConstructor
  @EqualsAndHashCode
  public static class Key implements Serializable {

    private static final long serialVersionUID = 1L;

    /** The member; {@code null} only while JPA fills a key it created empty. */
    @Nullable private UUID ownerId;

    /** The loaner type; {@code null} only while JPA fills a key it created empty. */
    @Nullable private UUID shipTypeId;
  }
}
