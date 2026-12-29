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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A client's batch of changes to the private notes of one loadout, as the ingest gateway relays it
 * after checking it against {@code change-set.schema.json#/$defs/loadoutNoteChangeSet}
 * (REQ-LXCH-007).
 *
 * @param ops the ops, applied in order
 * @param dryRun whether to report what would happen without writing
 */
public record ExchangeLoadoutNoteChangeSet(
    @NotNull @Size(min = 1, max = ExchangeLoadoutNoteChangeSet.MAX_OPS)
        List<@NotNull @Valid Op> ops,
    boolean dryRun) {

  /** The most ops one set holds. */
  public static final int MAX_OPS = 100;

  /** The op that writes a note. */
  public static final String SET = "set";

  /** The op that deletes a note. */
  public static final String DELETE = "delete";

  /**
   * One op.
   *
   * @param opId the client's id for the op, echoed in the result, or {@code null}
   * @param op {@code set} or {@code delete}
   * @param slot the slot of a new note
   * @param noteId the note to change or delete
   * @param version the counter of the note the client last saw
   * @param text the note's text; its length is checked with the write, so a long one refuses only
   *     its op
   */
  @Schema(name = "ExchangeLoadoutNoteOp")
  public record Op(
      @Nullable @Size(min = 1, max = 64) String opId,
      @NotNull @Pattern(regexp = "^(set|delete)$") String op,
      @Nullable String slot,
      @Nullable UUID noteId,
      @Nullable @Min(0) Long version,
      @Nullable String text) {

    /**
     * Whether the op deletes a note.
     *
     * @return {@code false} for a write
     */
    public boolean deletes() {
      return DELETE.equals(op);
    }

    /**
     * Whether the op has the fields its kind needs: a new note its slot, any other one its id and
     * counter, and a write its text.
     *
     * @return {@code true} when it can run
     */
    public boolean complete() {
      boolean stored = noteId != null && version != null && slot == null;
      boolean added = slot != null && noteId == null && version == null;
      return deletes() ? stored && text == null : (stored || added) && text != null;
    }

    /**
     * Names the op without the note's text, so no log or error message carries it.
     *
     * @return the text form without the text
     */
    @Override
    public @org.jetbrains.annotations.NotNull String toString() {
      return "ExchangeLoadoutNoteOp[op=" + op + ", noteId=" + noteId + ", version=" + version + "]";
    }
  }
}
