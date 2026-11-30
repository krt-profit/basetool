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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * An administrator's setting of one loaner pair (REQ-HANGAR-038). A pair that was never set has no
 * row and counts as {@link LoanerPairSetting#AUTOMATIC}; once set, the row stays, also when it is
 * set back to automatic, so its own {@code version} keeps counting and a stale form never matches a
 * newer setting. Two administrators collide only on the same pair.
 */
@Entity
@Table(name = "loaner_pair_override")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanerPairOverride {

  /** Stable identity, generated on persist; the subject of the pair's audit events. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** Optimistic-lock counter of this pair's setting. */
  @Version private Long version;

  /** The granting ship type. */
  @Column(name = "ship_type_id", nullable = false)
  private UUID shipTypeId;

  /** The loaner type. */
  @Column(name = "loaner_type_id", nullable = false)
  private UUID loanerTypeId;

  /** What the administrator set. */
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private LoanerPairSetting setting;

  /**
   * Starts the override of a pair that has none yet.
   *
   * @param pair the granting type and the loaner type it overrides
   * @param setting what the administrator set
   * @return the unsaved override
   */
  static @NotNull LoanerPairOverride of(
      @NotNull LoanerPair pair, @NotNull LoanerPairSetting setting) {
    LoanerPairOverride override = new LoanerPairOverride();
    override.shipTypeId = pair.shipTypeId();
    override.loanerTypeId = pair.loanerTypeId();
    override.setting = setting;
    return override;
  }

  /**
   * Returns the pair the override names.
   *
   * @return the granting type and the loaner type
   */
  @NotNull
  LoanerPair pair() {
    return new LoanerPair(shipTypeId, loanerTypeId);
  }

  /**
   * Changes the setting.
   *
   * @param changed what the administrator set now
   */
  void change(@NotNull LoanerPairSetting changed) {
    setting = changed;
  }

  /**
   * Points the override at the ship type that stays after a merge (REQ-DATA-042).
   *
   * @param retiredId the ship type merged away
   * @param survivorId the ship type that stays
   */
  void repoint(@NotNull UUID retiredId, @NotNull UUID survivorId) {
    if (shipTypeId.equals(retiredId)) {
      shipTypeId = survivorId;
    }
    if (loanerTypeId.equals(retiredId)) {
      loanerTypeId = survivorId;
    }
  }
}
