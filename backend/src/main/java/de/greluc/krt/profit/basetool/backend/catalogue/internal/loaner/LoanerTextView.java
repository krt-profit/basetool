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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeRsiIdentity;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads texts of the loaner matrix against one snapshot of the ship types (REQ-HANGAR-027…029):
 * their state, the proposal of an open text, the flag and the page's form of a text.
 */
final class LoanerTextView {

  /** The order of the tab „Texte": ship texts first, each kind by text ignoring case. */
  static final Comparator<LoanerMatrixText> TEXT_ORDER =
      Comparator.comparing(LoanerMatrixText::getKind)
          .thenComparing(LoanerMatrixText::getText, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(LoanerMatrixText::getText);

  private final Map<UUID, ShipType> shipTypes;
  private final LoanerTextProposals proposals;

  /**
   * Holds the snapshot.
   *
   * @param shipTypes the ship types by id
   * @param proposals the proposals over the same ship types
   */
  private LoanerTextView(
      @NotNull Map<UUID, ShipType> shipTypes, @NotNull LoanerTextProposals proposals) {
    this.shipTypes = shipTypes;
    this.proposals = proposals;
  }

  /**
   * Reads against a snapshot of the ship types.
   *
   * @param shipTypes every ship type, manufacturers reachable
   * @param identities the RSI identities of the ship types
   * @return the view over that snapshot
   */
  static @NotNull LoanerTextView of(
      @NotNull List<ShipType> shipTypes, @NotNull Collection<ShipTypeRsiIdentity> identities) {
    return new LoanerTextView(
        shipTypes.stream().collect(Collectors.toMap(ShipType::getId, Function.identity())),
        LoanerTextProposals.of(shipTypes, identities));
  }

  /**
   * Looks up a ship type of the snapshot.
   *
   * @param id the ship type
   * @return the ship type, or {@code null} when none has the id
   */
  @Nullable
  ShipType shipType(@NotNull UUID id) {
    return shipTypes.get(id);
  }

  /**
   * Returns the shown state of a text.
   *
   * @param text the stored text with its resolution and mapped types
   * @return its state
   */
  @NotNull
  LoanerTextStatus status(@NotNull LoanerMatrixText text) {
    return LoanerTextStatuses.status(text, shipTypes);
  }

  /**
   * Proposes the ship type of an open text.
   *
   * @param text the stored text; only an open one gets a proposal
   * @return the proposed ship type, or {@code null} for a text that is not open or finds none
   */
  @Nullable
  ShipType proposal(@NotNull LoanerMatrixText text) {
    LoanerTextProposals.Proposal proposal = proposalOf(text);
    return proposal == null ? null : proposal.shipType();
  }

  /**
   * Proposes the ship type of an open text with where the proposal comes from.
   *
   * @param text the stored text; only an open one gets a proposal
   * @return the proposal, or {@code null} for a text that is not open or finds none
   */
  @Nullable
  private LoanerTextProposals.Proposal proposalOf(@NotNull LoanerMatrixText text) {
    return text.getResolution() == LoanerTextResolution.OPEN
        ? proposals.proposal(text.getKind(), text.getText())
        : null;
  }

  /**
   * Tells why a text is confirmed only on its own.
   *
   * @param text the stored text with its kind, wording and resolution
   * @return the flag, or {@code null} when the text may be confirmed by selection
   */
  @Nullable
  LoanerTextFlag flag(@NotNull LoanerMatrixText text) {
    return LoanerTextForms.flag(text, proposal(text));
  }

  /**
   * Builds the page's form of a text.
   *
   * @param text the stored text the tab „Texte" shows
   * @return the text with its state, mapped types by name, proposal and flag
   */
  @NotNull
  LoanerMatrixTextDto toDto(@NotNull LoanerMatrixText text) {
    LoanerTextProposals.Proposal found = proposalOf(text);
    ShipType proposal = found == null ? null : found.shipType();
    List<LoanerMappedShipTypeDto> mapped =
        text.getShipTypeIds().stream()
            .map(id -> mapped(text.getKind(), id))
            .sorted(
                Comparator.comparing(LoanerMappedShipTypeDto::name, String.CASE_INSENSITIVE_ORDER))
            .toList();
    return new LoanerMatrixTextDto(
        text.getId(),
        text.getVersion(),
        text.getKind(),
        text.getText(),
        status(text),
        mapped,
        proposal == null ? null : mapped(text.getKind(), proposal.getId()),
        found == null ? null : found.source(),
        LoanerTextForms.flag(text, proposal));
  }

  /**
   * Builds the page's form of a ship type a text maps to.
   *
   * @param kind the cell the text comes from
   * @param id the ship type
   * @return its name and whether it rests
   */
  @NotNull
  private LoanerMappedShipTypeDto mapped(@NotNull LoanerTextKind kind, @NotNull UUID id) {
    ShipType shipType =
        Objects.requireNonNull(shipTypes.get(id), "a mapping names an existing ship type");
    return new LoanerMappedShipTypeDto(
        id, shipType.getName(), LoanerTextStatuses.rests(kind, shipType));
  }
}
