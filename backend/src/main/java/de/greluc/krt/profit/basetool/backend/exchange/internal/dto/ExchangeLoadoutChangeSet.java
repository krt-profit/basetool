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

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;

/**
 * A client's batch of loadout changes, as the ingest gateway relays it after checking it against
 * {@code change-set.schema.json#/$defs/loadoutChangeSet} (REQ-LXCH-006).
 *
 * @param ops the ops, applied in order
 * @param dryRun whether to report what would happen without writing
 */
public record ExchangeLoadoutChangeSet(
    @NotNull @Size(min = 1, max = ExchangeLoadoutChangeSet.MAX_OPS) List<@NotNull @Valid Op> ops,
    boolean dryRun)
    implements ExchangeOpSet<ExchangeLoadoutChangeSet.Op> {

  /** The most ops one set holds. */
  public static final int MAX_OPS = 100;

  /** The most slots, resets and weapon assignments all ops of one set name together. */
  public static final int MAX_SLOT_CHANGES = 2000;

  /**
   * Counts the slots, resets and weapon assignments of all ops.
   *
   * @return the number of slot changes
   */
  public int slotChanges() {
    return ops.stream().mapToInt(Op::slotChanges).sum();
  }

  @Override
  public boolean removes(@org.jetbrains.annotations.NotNull Op op) {
    return op.kind() == Kind.DELETE;
  }

  /**
   * One op. Each kind uses the fields the wire contract names for it.
   *
   * @param opId the client's id for the op, echoed in the result, or {@code null}
   * @param op {@code link}, {@code create}, {@code update}, {@code slots}, {@code activate} or
   *     {@code delete}
   * @param externalId the installation's own id for the loadout
   * @param loadoutId the loadout, as the loadout feed names it; for a create the id it had before
   *     it was deleted, for an activate the loadout to mark or {@code null} for none
   * @param shipId the ship of a create or an activate
   * @param loanerId the loaner of a create or an activate, instead of a ship
   * @param name the name; {@code null} in an update keeps it
   * @param erkulUrl the Erkul link, possibly none; {@code null} in an update keeps it
   * @param paint the paint, possibly the factory one; {@code null} keeps it
   * @param slots the slots to set or to leave explicitly empty
   * @param resetSlots the slots that hold the factory part again
   * @param assignments the weapon assignments to set
   * @param resetAssignments the top mounts the preset decides again
   * @param version the counter of name and link the client last saw
   * @param slotsVersion the counter of slots, paint and weapon assignment the client last saw
   * @param activeVersion the counter of the ship's active mark the client last saw
   * @param override whether to create a loadout again that was deleted elsewhere
   */
  @Schema(name = "ExchangeLoadoutOp")
  public record Op(
      @Nullable @Size(min = 1, max = 64) String opId,
      @NotNull @Pattern(regexp = "^(link|create|update|slots|activate|delete)$") String op,
      @Nullable @Size(min = 1, max = 128) String externalId,
      @Nullable @Size(min = 1, max = 128) String loadoutId,
      @Nullable @Size(min = 1, max = 128) String shipId,
      @Nullable @Size(min = 1, max = 128) String loanerId,
      @Nullable String name,
      @Nullable
          @Schema(
              implementation = String.class,
              nullable = true,
              description = "The Erkul link; null for none, absent to keep it")
          ExchangeErkulLinkChoice erkulUrl,
      @Nullable @Valid Paint paint,
      @Size(max = MAX_SLOT_CHANGES) List<@NotNull @Valid Slot> slots,
      @Size(max = MAX_SLOT_CHANGES) List<@NotNull String> resetSlots,
      @Size(max = MAX_SLOT_CHANGES) List<@NotNull @Valid ExchangeSlotAssignmentDto> assignments,
      @Size(max = MAX_SLOT_CHANGES) List<@NotNull String> resetAssignments,
      @Nullable @Min(0) Long version,
      @Nullable @Min(0) Long slotsVersion,
      @Nullable @Min(0) Long activeVersion,
      @Nullable Boolean override) {

    /**
     * Reads a list the op leaves out as an empty one.
     *
     * @param opId the client's id for the op
     * @param op the op's kind
     * @param externalId the installation's own id
     * @param loadoutId the loadout
     * @param shipId the ship
     * @param loanerId the loaner
     * @param name the name
     * @param erkulUrl the Erkul link
     * @param paint the paint
     * @param slots the slots to set
     * @param resetSlots the slots to reset
     * @param assignments the weapon assignments to set
     * @param resetAssignments the weapon assignments to reset
     * @param version the counter of name and link
     * @param slotsVersion the counter of the slots
     * @param activeVersion the counter of the mark
     * @param override whether to create a deleted loadout again
     */
    public Op {
      slots = Objects.requireNonNullElse(slots, List.of());
      resetSlots = Objects.requireNonNullElse(resetSlots, List.of());
      assignments = Objects.requireNonNullElse(assignments, List.of());
      resetAssignments = Objects.requireNonNullElse(resetAssignments, List.of());
    }

    /**
     * The op's kind.
     *
     * @return the kind {@link #op} names
     * @throws IllegalArgumentException when it names none; the gateway's schema and the pattern
     *     keep such an op from arriving
     */
    public @org.jetbrains.annotations.NotNull Kind kind() {
      return Kind.of(op);
    }

    /**
     * Counts what the op changes of the slots.
     *
     * @return the number of slots, resets and weapon assignments
     */
    @JsonIgnore
    int slotChanges() {
      return slots.size() + resetSlots.size() + assignments.size() + resetAssignments.size();
    }
  }

  /** What an op does. */
  @RequiredArgsConstructor
  public enum Kind {
    /** Attaches the installation's id to a loadout. */
    LINK("link"),
    /** Creates a loadout. */
    CREATE("create"),
    /** Changes name and Erkul link. */
    UPDATE("update"),
    /** Changes slots, paint and weapon assignment. */
    SLOTS("slots"),
    /** Marks a loadout of a ship active, or none. */
    ACTIVATE("activate"),
    /** Deletes a loadout. */
    DELETE("delete");

    /** The op's name on the wire. */
    private final String wire;

    /**
     * Reads a kind.
     *
     * @param op the op's name
     * @return the kind
     * @throws IllegalArgumentException when no kind has the name
     */
    static @org.jetbrains.annotations.NotNull Kind of(
        @org.jetbrains.annotations.NotNull String op) {
      return Arrays.stream(values())
          .filter(kind -> kind.wire.equals(op))
          .findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Unknown loadout operation: " + op));
    }
  }

  /**
   * The paint of a loadout.
   *
   * @param itemBt the paint, or {@code null} for the factory one
   */
  @Schema(name = "ExchangeLoadoutOpPaint")
  public record Paint(@Nullable UUID itemBt) {}

  /**
   * One slot to set.
   *
   * @param slot the slot's path
   * @param itemBt the part, or {@code null} to leave the slot explicitly empty
   * @param acquisition how the member got the part, or {@code null} when not stated
   * @param blueprintGuid the blueprint a crafted part was made from, or {@code null}
   * @param qualities the qualities of a crafted part, or {@code null}
   */
  @Schema(name = "ExchangeLoadoutOpSlot")
  public record Slot(
      @NotNull String slot,
      @Nullable UUID itemBt,
      @Nullable Acquisition acquisition,
      @Nullable UUID blueprintGuid,
      @Nullable @Size(max = 64) List<@NotNull @Valid ExchangePartQualityDto> qualities) {}
}
