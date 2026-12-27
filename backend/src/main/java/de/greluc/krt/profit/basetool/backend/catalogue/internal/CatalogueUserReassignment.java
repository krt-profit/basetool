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

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.UserReassignmentParticipant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The catalogue's part of the account merge (REQ-SEC-046): nothing in it belongs to a member. Who
 * ran an import, corrected a value, closed a review case or added a material alias stays.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class CatalogueUserReassignment implements UserReassignmentParticipant {

  static final int POSITION = 270;

  @Override
  public int position() {
    return POSITION;
  }

  @Override
  public @NotNull List<OwnedRows> followsTheMember() {
    return List.of();
  }

  @Override
  public @NotNull List<String> staysWithTheAct() {
    return List.of(
        "p4k_import_job.created_by",
        "p4k_import_run.created_by",
        "p4k_correction.created_by",
        "p4k_correction.lifted_by",
        "p4k_correction_reason_history.replaced_by",
        "p4k_review_case.resolved_by",
        "p4k_review_case.ship_repair_by",
        "material_external_alias.created_by");
  }

  @Override
  public void assertMergeable(@NotNull UUID source, @NotNull UUID target) {}

  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    return List.of();
  }
}
