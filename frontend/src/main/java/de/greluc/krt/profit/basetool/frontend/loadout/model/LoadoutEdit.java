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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintRecipePositionDto;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** One edit of a draft; {@code kind} names it in JSON. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind")
@JsonSubTypes({
  @JsonSubTypes.Type(value = LoadoutEdit.Mount.class, name = "MOUNT"),
  @JsonSubTypes.Type(value = LoadoutEdit.Empty.class, name = "EMPTY"),
  @JsonSubTypes.Type(value = LoadoutEdit.Reset.class, name = "RESET"),
  @JsonSubTypes.Type(value = LoadoutEdit.Assign.class, name = "ASSIGN"),
  @JsonSubTypes.Type(value = LoadoutEdit.Acquire.class, name = "ACQUIRE"),
  @JsonSubTypes.Type(value = LoadoutEdit.ChooseBlueprint.class, name = "BLUEPRINT"),
  @JsonSubTypes.Type(value = LoadoutEdit.StateQuality.class, name = "QUALITY"),
  @JsonSubTypes.Type(value = LoadoutEdit.Paint.class, name = "PAINT")
})
public sealed interface LoadoutEdit {

  /**
   * Mounts a part.
   *
   * @param slots the paths of the slots; several only for slots with nothing below them
   * @param itemId the part
   */
  record Mount(@NotNull @Unmodifiable List<String> slots, @NotNull UUID itemId)
      implements LoadoutEdit {

    /**
     * Copies the slots.
     *
     * @param slots the paths of the slots
     * @param itemId the part
     */
    public Mount {
      slots = List.copyOf(slots);
      Objects.requireNonNull(itemId, "itemId");
    }
  }

  /**
   * Leaves slots empty.
   *
   * @param slots the paths of the slots; several only for slots with nothing below them
   */
  record Empty(@NotNull @Unmodifiable List<String> slots) implements LoadoutEdit {

    /**
     * Copies the slots.
     *
     * @param slots the paths of the slots
     */
    public Empty {
      slots = List.copyOf(slots);
    }
  }

  /**
   * Goes back to the factory parts of slots and of everything below them.
   *
   * @param slots the paths of the slots
   */
  record Reset(@NotNull @Unmodifiable List<String> slots) implements LoadoutEdit {

    /**
     * Copies the slots.
     *
     * @param slots the paths of the slots
     */
    public Reset {
      slots = List.copyOf(slots);
    }
  }

  /**
   * States who fires top mounts.
   *
   * @param slots the paths of the mounts
   * @param assignment who fires them, or {@code null} for the preset
   */
  record Assign(@NotNull @Unmodifiable List<String> slots, @Nullable WeaponAssignment assignment)
      implements LoadoutEdit {

    /**
     * Copies the slots.
     *
     * @param slots the paths of the mounts
     * @param assignment who fires them
     */
    public Assign {
      slots = List.copyOf(slots);
    }
  }

  /**
   * States how the member got the parts of slots.
   *
   * @param slots the paths of the slots
   * @param itemId the part a slot without an entry holds
   * @param acquisition how the member got the parts
   */
  record Acquire(
      @NotNull @Unmodifiable List<String> slots,
      @NotNull UUID itemId,
      @NotNull Acquisition acquisition)
      implements LoadoutEdit {

    /**
     * Copies the slots.
     *
     * @param slots the paths of the slots
     * @param itemId the part a slot without an entry holds
     * @param acquisition how the member got the parts
     */
    public Acquire {
      slots = List.copyOf(slots);
      Objects.requireNonNull(itemId, "itemId");
      Objects.requireNonNull(acquisition, "acquisition");
    }
  }

  /**
   * Names the blueprint crafted parts were made from; their qualities belong to the former one.
   *
   * @param slots the paths of the slots
   * @param blueprintGuid the blueprint's P4K GUID, or {@code null} for none
   */
  record ChooseBlueprint(@NotNull @Unmodifiable List<String> slots, @Nullable UUID blueprintGuid)
      implements LoadoutEdit {

    /**
     * Copies the slots.
     *
     * @param slots the paths of the slots
     * @param blueprintGuid the blueprint's P4K GUID
     */
    public ChooseBlueprint {
      slots = List.copyOf(slots);
    }
  }

  /**
   * States one quality of crafted parts, which come from the blueprint the quality belongs to.
   *
   * @param slots the paths of the slots
   * @param blueprintGuid the P4K GUID of the blueprint with the recipe position
   * @param position the recipe position
   * @param quality the quality there, or {@code null} when it is not known
   */
  record StateQuality(
      @NotNull @Unmodifiable List<String> slots,
      @NotNull UUID blueprintGuid,
      @NotNull BlueprintRecipePositionDto position,
      @Nullable Integer quality)
      implements LoadoutEdit {

    /**
     * Copies the slots.
     *
     * @param slots the paths of the slots
     * @param blueprintGuid the blueprint with the recipe position
     * @param position the recipe position
     * @param quality the quality there
     */
    public StateQuality {
      slots = List.copyOf(slots);
      Objects.requireNonNull(blueprintGuid, "blueprintGuid");
      Objects.requireNonNull(position, "position");
    }
  }

  /**
   * Chooses the paint.
   *
   * @param itemId the paint, or {@code null} for the factory paint
   */
  record Paint(@Nullable UUID itemId) implements LoadoutEdit {}
}
