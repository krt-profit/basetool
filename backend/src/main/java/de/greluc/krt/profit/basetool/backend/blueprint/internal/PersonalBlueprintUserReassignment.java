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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsReassignment;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The blueprint module's part of the account merge: the personal blueprints follow the member, a
 * product both accounts own is kept once.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class PersonalBlueprintUserReassignment extends OwnedRowsReassignment {

  static final int POSITION = 50;

  private static final OwnedRows BLUEPRINTS =
      OwnedRows.deduped("personal_blueprint", "owner_user_id", "product_key");
  private static final OwnedRows CHOICES =
      OwnedRows.deduped("blueprint_external_alias", "created_by", "source_system", "external_name");
  private final BlueprintExternalAliasRepository aliases;
  private final BlueprintAliasReviews reviews;

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that moves owned blueprints
   * @param aliases the case-insensitive import mappings
   * @param reviews the review queue invalidation publisher
   */
  public PersonalBlueprintUserReassignment(
      @NotNull OwnedRowsMover mover,
      @NotNull BlueprintExternalAliasRepository aliases,
      @NotNull BlueprintAliasReviews reviews) {
    super(
        mover,
        POSITION,
        List.of(BLUEPRINTS),
        List.of(
            "member_blueprint_sharing.user_id",
            "blueprint_external_alias.submitted_by",
            "default_blueprint.created_by"));
    this.aliases = aliases;
    this.reviews = reviews;
  }

  @Override
  public @NotNull List<OwnedRows> followsTheMember() {
    return List.of(BLUEPRINTS, CHOICES);
  }

  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    var moved = new ArrayList<>(super.reassign(source, target));
    int dropped = aliases.dropDuplicateChoices(source.toString(), target.toString());
    int transferred = aliases.transferChoices(source.toString(), target.toString());
    if (transferred + dropped > 0) {
      moved.add(new Moved(CHOICES.qualified(), transferred, dropped));
      reviews.changed();
    }
    return moved;
  }
}
