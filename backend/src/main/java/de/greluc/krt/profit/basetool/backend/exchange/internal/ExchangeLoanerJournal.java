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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Owns the journal state of a member's loaner: what the loaner writer records and what an undo
 * reads back to put the loaner's location, fitted mark, unit and hide mark back (REQ-XCH-022,
 * REQ-XCH-060, ADR-0285). No undo creates or removes a loaner.
 */
@Component
@RequiredArgsConstructor
public class ExchangeLoanerJournal implements ExchangeEntryRestorer {

  private static final String LOCATION = "location";
  private static final String ORG_UNIT = "orgUnit";

  private final ShipRepository shipRepository;
  private final ShipCommands shipCommands;
  private final LoanerCommands loanerCommands;
  private final ExchangeRestorablePlaces places;
  private final ExchangeChangeRepository changeRepository;
  private final ObjectMapper objectMapper;

  @Override
  public @NotNull ExchangeResource resource() {
    return ExchangeResource.LOANER;
  }

  /**
   * Puts the loaner back to its state before the client's first write, while the member still holds
   * it and nothing else changed it since; its earlier unit only while that is one of the member's
   * stampable units. Takes the member's loaner locks before the loaner's row.
   *
   * @param scope the member, the client and the member's memberships
   * @param group the client's writes to the loaner, newest first
   * @return {@code null} when restored, {@code GONE} when the member no longer holds the loaner,
   *     its earlier state cannot be read or its earlier place is gone, {@code CHANGED_AFTERWARDS}
   *     when something else changed it
   */
  @Override
  public @Nullable String restore(
      @NotNull UndoScope scope, @NotNull List<ExchangeJournalEntry> group) {
    ExchangeJournalEntry newest = group.getFirst();
    UUID member = scope.member();
    UUID loanerId = ExchangeIds.parse(newest.getEntityKey());
    String beforeJson = group.getLast().getBeforeState();
    shipCommands.lockLoaners(member);
    Optional<Ship> held =
        loanerId == null ? Optional.empty() : shipRepository.lockLoanerOf(loanerId, member);
    if (held.isEmpty() || beforeJson == null) {
      return ExchangeUndoService.GONE;
    }
    if (ExchangeEntryRestorer.changedAfterwards(
        changeRepository, member, newest, newest.getEntityKey())) {
      return ExchangeUndoService.CHANGED_AFTERWARDS;
    }
    JsonNode node = objectMapper.readTree(beforeJson);
    Ship loaner = held.get();
    State before = State.read(node);
    if (State.unreadable(node)
        || (before.location() != null && !places.allows(before.location(), loaner))) {
      return ExchangeUndoService.GONE;
    }
    restoreFields(member, loaner, before);
    UUID unit = before.orgUnit();
    if (!Objects.equals(unit, ExchangeShipJournal.orgUnitIdOf(loaner))
        && (unit == null || scope.stampableUnits().get().contains(unit))) {
      shipCommands.changeShipOrgUnit(
          member, loaner.getId(), unit, loaner.getOwningOrgUnitVersion());
    }
    if (before.hidden() != shipRepository.isHiddenLoaner(loaner.getId())) {
      loanerCommands.setLoanerHidden(member, loaner.getId(), before.hidden());
    }
    return null;
  }

  /**
   * Puts the loaner's location and fitted mark back when they differ.
   *
   * @param member the loaner's holder
   * @param loaner the loaner, locked
   * @param before the state to put back
   */
  private void restoreFields(@NotNull UUID member, @NotNull Ship loaner, @NotNull State before) {
    UUID location = loaner.getLocation() == null ? null : loaner.getLocation().getId();
    if (Objects.equals(location, before.location()) && loaner.isFitted() == before.fitted()) {
      return;
    }
    loanerCommands.updateLoaner(
        member,
        loaner.getId(),
        before.location(),
        before.fitted(),
        Objects.requireNonNullElse(loaner.getVersion(), 0L));
  }

  /**
   * What the journal holds of a loaner: its type for the label, the fields a client writes and its
   * hide mark.
   *
   * @param shipType the loaner type, or {@code null} when the state names none
   * @param location the location, or {@code null} for none
   * @param fitted whether it is fitted
   * @param orgUnit the org unit, or {@code null} for none
   * @param hidden whether the member hid it
   */
  record State(
      @Nullable UUID shipType,
      @Nullable UUID location,
      boolean fitted,
      @Nullable UUID orgUnit,
      boolean hidden) {

    /**
     * Captures a loaner.
     *
     * @param loaner the loaner
     * @param hidden whether the member hid it
     * @return its state
     */
    static @NotNull State of(@NotNull Ship loaner, boolean hidden) {
      return new State(
          loaner.getShipType().getId(),
          loaner.getLocation() == null ? null : loaner.getLocation().getId(),
          loaner.isFitted(),
          ExchangeShipJournal.orgUnitIdOf(loaner),
          hidden);
    }

    /**
     * Returns the same state with another hide mark.
     *
     * @param hidden whether the member hid the loaner
     * @return the state
     */
    @NotNull
    State withHidden(boolean hidden) {
      return new State(shipType, location, fitted, orgUnit, hidden);
    }

    /**
     * Turns the state into the journal's JSON shape.
     *
     * @return the state as the journal stores it
     */
    @NotNull
    Map<String, Object> toJournal() {
      Map<String, Object> state = new LinkedHashMap<>();
      state.put("shipType", shipType == null ? null : shipType.toString());
      state.put(LOCATION, location == null ? null : location.toString());
      state.put("fitted", fitted);
      state.put(ORG_UNIT, orgUnit == null ? null : orgUnit.toString());
      state.put("hidden", hidden);
      return state;
    }

    /**
     * Reads a state the journal stores.
     *
     * @param node the state
     * @return the state
     */
    static @NotNull State read(@NotNull JsonNode node) {
      return new State(
          ExchangeJournalJson.uuid(node, "shipType"),
          ExchangeJournalJson.uuid(node, LOCATION),
          node.path("fitted").asBoolean(false),
          ExchangeJournalJson.uuid(node, ORG_UNIT),
          node.path("hidden").asBoolean(false));
    }

    /**
     * Whether a stored state names a location or an org unit that is no id, so that restoring it
     * would lose data.
     *
     * @param node the state
     * @return {@code true} when the state cannot be restored as it was
     */
    static boolean unreadable(@NotNull JsonNode node) {
      return notAnId(node, LOCATION) || notAnId(node, ORG_UNIT);
    }

    /**
     * Whether a field holds a text that is no id.
     *
     * @param node the state
     * @param field the field
     * @return {@code true} when the field holds a text that does not read as an id
     */
    private static boolean notAnId(@NotNull JsonNode node, @NotNull String field) {
      return ExchangeJournalJson.text(node, field) != null
          && ExchangeJournalJson.uuid(node, field) == null;
    }
  }
}
