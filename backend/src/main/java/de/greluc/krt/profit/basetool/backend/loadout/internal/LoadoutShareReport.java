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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A member's report about a shared loadout (REQ-LOADOUT-041). It keeps the name and the ship type
 * as they were and outlives the loadout. The statements of its repository write it.
 */
@Entity
@Table(name = "loadout_share_report")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoadoutShareReport {

  /** The longest name of a ship type a report keeps. */
  static final int MAX_SHIP_TYPE = 255;

  /** The report's id. */
  @Id private UUID id;

  /** The reported loadout, which may be gone. */
  @Column(name = "loadout_id", nullable = false, updatable = false)
  private UUID loadoutId;

  /** The loadout's name at the time of the report. */
  @Column(
      name = "reported_name",
      nullable = false,
      updatable = false,
      length = LoadoutLimits.MAX_NAME)
  private String reportedName;

  /** The name of the ship's type at the time of the report. */
  @Column(name = "ship_type_name", nullable = false, updatable = false, length = MAX_SHIP_TYPE)
  private String shipTypeName;

  /** The loadout's owner, an {@code app_user.id}. */
  @Column(name = "owner_id", nullable = false)
  private UUID ownerId;

  /** The reporter, an {@code app_user.id}; {@code null} once the account is gone. */
  @Column(name = "reporter_id")
  private UUID reporterId;

  /** The reporter's sentence, or {@code null}. */
  @Column(name = "report_text", length = LoadoutShareReportRequest.MAX_TEXT)
  private String text;

  /** When it was reported. */
  @Column(name = "reported_at", nullable = false, updatable = false)
  private Instant reportedAt;

  /** When an administrator closed it; {@code null} while it is open. */
  @Column(name = "closed_at")
  private Instant closedAt;

  /** How it was closed; {@code null} while it is open. */
  @Enumerated(EnumType.STRING)
  @Column(name = "outcome", length = 20)
  private LoadoutReportOutcome outcome;
}
