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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintRecipePositionDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.Acquisition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartRecipeDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ProvenancePanel;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ProvenancePanel.BlueprintOption;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ProvenancePanel.QualityField;
import de.greluc.krt.profit.basetool.frontend.loadout.model.RecipeQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedEntryDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.json.JsonMapper;

/**
 * Prepares what the slot panels ask about the origin of a part (REQ-LOADOUT-007, REQ-LOADOUT-028).
 */
final class ProvenancePanels {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private ProvenancePanels() {}

  /**
   * Prepares the panels of the slots that hold a part.
   *
   * @param resolved the resolved loadout
   * @return the panels by slot path; none for an empty slot or a part that no longer holds
   */
  static @NotNull @Unmodifiable Map<String, ProvenancePanel> of(
      @NotNull LoadoutPreviewDto resolved) {
    Map<UUID, List<PartRecipeDto>> recipes =
        resolved.recipes().stream().collect(Collectors.groupingBy(PartRecipeDto::itemId));
    Map<String, ProvenancePanel> panels = new HashMap<>();
    for (ResolvedSlotDto slot : resolved.slots()) {
      ResolvedEntryDto entry = slot.entry();
      if (slot.part() != null && (entry == null || !entry.stale())) {
        UUID itemId = slot.part().itemId();
        panels.putIfAbsent(
            slot.path(), panel(itemId, entry, recipes.getOrDefault(itemId, List.of())));
      }
    }
    return Map.copyOf(panels);
  }

  private static @NotNull ProvenancePanel panel(
      @NotNull UUID itemId,
      @Nullable ResolvedEntryDto entry,
      @NotNull List<PartRecipeDto> recipes) {
    Acquisition acquisition =
        entry == null || entry.acquisition() == null ? Acquisition.UNKNOWN : entry.acquisition();
    if (entry == null || acquisition != Acquisition.CRAFTED) {
      return new ProvenancePanel(
          itemId,
          acquisition,
          entry == null ? null : entry.blueprintOwned(),
          List.of(),
          false,
          null,
          List.of(),
          false);
    }
    PartRecipeDto made = madeFrom(entry.blueprintGuid(), recipes);
    return new ProvenancePanel(
        itemId,
        acquisition,
        entry.blueprintOwned(),
        recipes.size() > 1 ? options(recipes, made) : List.of(),
        recipes.size() > 1 && made == null,
        made == null ? null : made.blueprintGuid(),
        made == null ? List.of() : fields(made.qualities(), entry.qualities()),
        entry.blueprintGone() || entry.qualities().stream().anyMatch(ResolvedQualityDto::stale));
  }

  private static @Nullable PartRecipeDto madeFrom(
      @Nullable UUID blueprintGuid, @NotNull List<PartRecipeDto> recipes) {
    return recipes.stream()
        .filter(recipe -> recipe.blueprintGuid().equals(blueprintGuid))
        .findFirst()
        .orElse(recipes.size() == 1 ? recipes.getFirst() : null);
  }

  private static @NotNull List<BlueprintOption> options(
      @NotNull List<PartRecipeDto> recipes, @Nullable PartRecipeDto made) {
    List<BlueprintOption> options = new ArrayList<>();
    for (PartRecipeDto recipe : recipes) {
      options.add(
          new BlueprintOption(
              recipe.blueprintGuid(), recipe.name(), options.size() + 1, recipe == made));
    }
    return options;
  }

  private static @NotNull List<QualityField> fields(
      @NotNull List<RecipeQualityDto> positions, @NotNull List<ResolvedQualityDto> stated) {
    Map<BlueprintRecipePositionDto, Integer> qualities =
        stated.stream()
            .collect(
                Collectors.toMap(
                    ResolvedQualityDto::position, ResolvedQualityDto::quality, (one, _) -> one));
    List<QualityField> fields = new ArrayList<>();
    for (RecipeQualityDto position : positions) {
      boolean shared =
          positions.stream()
              .anyMatch(
                  other -> other != position && Objects.equals(other.name(), position.name()));
      fields.add(
          new QualityField(
              MAPPER.writeValueAsString(position.position()),
              position.name(),
              fields.size() + 1,
              shared,
              qualities.get(position.position())));
    }
    return fields;
  }
}
