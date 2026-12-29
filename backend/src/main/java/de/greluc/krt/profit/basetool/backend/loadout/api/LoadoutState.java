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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemName;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Everything a write of a loadout can change, as it is stored (REQ-LXCH-008). It holds neither the
 * private notes nor a share, and does not tell that there are any.
 *
 * @param id the loadout
 * @param shipId its ship, a {@code ship.id}
 * @param name its name, member free text
 * @param erkulUrl its link, or {@code null}
 * @param paintItemId its paint, or {@code null} for the factory one
 * @param buildVersion the Build its slots were last saved against, or {@code null}
 * @param counters its counters
 * @param activeSince when it was marked active, or {@code null} while it is not
 * @param entries the slots the member set, by path
 * @param assignments the weapon assignments the member set, by path
 * @param itemNames what the parts and the paint are called; empty in a state kept without
 */
public record LoadoutState(
    @NotNull UUID id,
    @NotNull UUID shipId,
    @NotNull String name,
    @Nullable String erkulUrl,
    @Nullable UUID paintItemId,
    @Nullable String buildVersion,
    @NotNull @JsonDeserialize(using = LoadoutState.CounterReader.class) LoadoutCounters counters,
    @With @Nullable Instant activeSince,
    @NotNull @Unmodifiable List<SlotEntryDto> entries,
    @NotNull @Unmodifiable List<SlotAssignmentDto> assignments,
    @NotNull @Unmodifiable List<ItemName> itemNames) {

  /**
   * Copies the lists; absent names read as none.
   *
   * @param id the loadout
   * @param shipId its ship
   * @param name its name
   * @param erkulUrl its link
   * @param paintItemId its paint
   * @param buildVersion the Build it was saved against
   * @param counters its counters
   * @param activeSince when it was marked active
   * @param entries the slots the member set
   * @param assignments the weapon assignments
   * @param itemNames the names of the items
   */
  public LoadoutState {
    Objects.requireNonNull(counters);
    entries = List.copyOf(entries);
    assignments = List.copyOf(assignments);
    itemNames = List.copyOf(Objects.requireNonNullElse(itemNames, List.of()));
  }

  /** Reads the journal counters of a loadout, including one captured with its ship. */
  public static final class CounterReader extends ValueDeserializer<LoadoutCounters> {

    /** A missing counter provides no evidence of an initial version of zero. */
    private record JournalVersions(
        @Nullable Long label, @Nullable Long equipment, @Nullable Long activeMark) {}

    /**
     * Reads all three versions together.
     *
     * @param parser the journal entry's counters
     * @param context the journal's deserialization context
     * @return the counters, or {@code null} if any version is absent
     */
    @Override
    public @Nullable LoadoutCounters deserialize(
        @NotNull JsonParser parser, @NotNull DeserializationContext context) {
      JournalVersions fields = context.readValue(parser, JournalVersions.class);
      return fields.label() == null || fields.equipment() == null || fields.activeMark() == null
          ? null
          : new LoadoutCounters(fields.label(), fields.equipment(), fields.activeMark());
    }
  }
}
