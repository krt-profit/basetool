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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerTextMappingRefusedException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeRsiIdentityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LoanerGrantsLock;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * An administrator's mappings of the loaner matrix's texts (REQ-HANGAR-027, REQ-HANGAR-028):
 * confirming an open text, changing a confirmed one, setting one to ignore, mapping an ignored one,
 * and confirming the selected open texts in one step. Each write takes the loaner-grants lock,
 * checks the text's own counter, records its act in the {@code CATALOGUE} audit area, is followed
 * by {@link LoanerMatrixApplications} (the revision in force is read through the mappings at once,
 * and a pending revision applies once its last text is resolved) and tells the open matrix pages
 * once it commits (REQ-HANGAR-031).
 */
@Service
@RequiredArgsConstructor
public class LoanerTextMappings {

  /** Most ship types one text maps to; the widest grouped forms name a handful. */
  public static final int MAX_SHIP_TYPES = 20;

  /** Most texts one confirmation by selection holds. */
  public static final int MAX_SELECTED_TEXTS = 500;

  private final LoanerMatrixTextRepository texts;
  private final ShipTypeRepository shipTypes;
  private final ShipTypeRsiIdentityRepository rsiIdentities;
  private final LoanerGrantsLock grantsLock;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync liveSync;
  private final LoanerMatrixApplications applications;

  /**
   * Maps a text to ship types: confirms an open text, changes a confirmed one, or maps an ignored
   * one. A request naming the types the text already maps to changes and records nothing.
   *
   * @param id the text
   * @param expectedVersion the text's counter the administrator last saw
   * @param shipTypeIds the ship types the text maps to
   * @return the text after the write
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no text has the id
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   * @throws LoanerTextMappingRefusedException when a type is unknown, or a loaner text would map to
   *     a type that is no flight-ready game type
   */
  @Transactional
  public @NotNull LoanerMatrixTextDto map(
      @NotNull UUID id, long expectedVersion, @NotNull Collection<UUID> shipTypeIds) {
    grantsLock.lock();
    LoanerMatrixText text = require(id);
    OptimisticLock.checkRequired(text.getVersion(), expectedVersion, LoanerMatrixText.class, id);
    LoanerTextView view = LoanerTextView.of(shipTypes.findAll(), rsiIdentities.findAll());
    Set<UUID> mapped = validated(text.getKind(), shipTypeIds, view);
    LoanerTextResolution before = text.getResolution();
    Set<UUID> previous = Set.copyOf(text.getShipTypeIds());
    if (before == LoanerTextResolution.CONFIRMED && previous.equals(mapped)) {
      return view.toDto(text);
    }
    final LoanerWaitingReason waiting = applications.waitingReason();
    text.confirm(mapped);
    texts.flush();
    AuditEventType event =
        switch (before) {
          case OPEN -> CatalogueAuditEventType.CATALOGUE_LOANER_TEXT_CONFIRMED;
          case CONFIRMED -> CatalogueAuditEventType.CATALOGUE_LOANER_TEXT_REMAPPED;
          case IGNORED -> CatalogueAuditEventType.CATALOGUE_LOANER_TEXT_UNIGNORED;
        };
    record(event, text, previous, mapped, applications.mappingsChanged());
    LoanerMatrixTextDto written = view.toDto(text);
    applications.settleAfterMappings(waiting);
    liveSync.loanerMatrixChanged();
    return written;
  }

  /**
   * Sets a text to ignore: it maps to no ship type and grants nothing. A text already ignored
   * changes and records nothing.
   *
   * @param id the text
   * @param expectedVersion the text's counter the administrator last saw
   * @return the text after the write
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no text has the id
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   */
  @Transactional
  public @NotNull LoanerMatrixTextDto ignore(@NotNull UUID id, long expectedVersion) {
    grantsLock.lock();
    LoanerMatrixText text = require(id);
    OptimisticLock.checkRequired(text.getVersion(), expectedVersion, LoanerMatrixText.class, id);
    LoanerTextView view = LoanerTextView.of(shipTypes.findAll(), rsiIdentities.findAll());
    if (text.getResolution() == LoanerTextResolution.IGNORED) {
      return view.toDto(text);
    }
    Set<UUID> previous = Set.copyOf(text.getShipTypeIds());
    final LoanerWaitingReason waiting = applications.waitingReason();
    text.ignore();
    texts.flush();
    record(
        CatalogueAuditEventType.CATALOGUE_LOANER_TEXT_IGNORED,
        text,
        previous,
        Set.of(),
        applications.mappingsChanged());
    LoanerMatrixTextDto written = view.toDto(text);
    applications.settleAfterMappings(waiting);
    liveSync.loanerMatrixChanged();
    return written;
  }

  /**
   * Confirms the open texts an administrator selected, in one step and all or none. A grouped text
   * or one without a proposal is confirmed only on its own. Each text is its own mapping write: one
   * the revision in force holds brings the members' loaners in line at once, and each text's event
   * carries the loaner totals of its own write.
   *
   * @param choices the selected texts with their mappings
   * @return how many texts were confirmed
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when a text is gone
   * @throws ObjectOptimisticLockingFailureException when a text's counter is stale
   * @throws LoanerTextMappingRefusedException when a text is not open, is grouped, has no proposal
   *     or would map against the rules of {@link #map}
   */
  @Transactional
  public int confirmSelected(@NotNull List<LoanerTextChoice> choices) {
    grantsLock.lock();
    final LoanerWaitingReason waiting = applications.waitingReason();
    Map<UUID, LoanerMatrixText> byId =
        texts.findByIdIn(choices.stream().map(LoanerTextChoice::id).toList()).stream()
            .collect(Collectors.toMap(LoanerMatrixText::getId, Function.identity()));
    LoanerTextView view = LoanerTextView.of(shipTypes.findAll(), rsiIdentities.findAll());
    Map<LoanerMatrixText, Set<UUID>> selected = new LinkedHashMap<>();
    for (LoanerTextChoice choice : choices) {
      LoanerMatrixText text =
          Entities.require(Optional.ofNullable(byId.get(choice.id())), "Loaner text not found");
      OptimisticLock.checkRequired(
          text.getVersion(), choice.version(), LoanerMatrixText.class, text.getId());
      if (text.getResolution() != LoanerTextResolution.OPEN) {
        throw new LoanerTextMappingRefusedException(
            LoanerTextMappingRefusedException.Reason.NOT_OPEN);
      }
      if (view.flag(text) != null) {
        throw new LoanerTextMappingRefusedException(
            LoanerTextMappingRefusedException.Reason.CONFIRM_ALONE);
      }
      selected.put(text, validated(text.getKind(), choice.shipTypeIds(), view));
    }
    Set<LoanerTextKey> inForce = applications.inForceTexts();
    selected.forEach((text, mapped) -> {
      text.confirm(mapped);
      texts.flush();
      LoanerGrantOutcome loaners =
          inForce.contains(LoanerTextKey.of(text))
              ? applications.mappingsChanged()
              : LoanerGrantOutcome.NONE;
      record(
          CatalogueAuditEventType.CATALOGUE_LOANER_TEXT_CONFIRMED, text, Set.of(), mapped, loaners);
    });
    applications.settleAfterMappings(waiting);
    liveSync.loanerMatrixChanged();
    return choices.size();
  }

  /**
   * Checks the ship types a text would map to against the mapping rules.
   *
   * @param kind the cell the text comes from
   * @param shipTypeIds the ship types asked for
   * @param view the snapshot of the ship types
   * @return the distinct ship types
   * @throws LoanerTextMappingRefusedException when a type is unknown, or a loaner text names a type
   *     that is no flight-ready game type
   */
  private static @NotNull Set<UUID> validated(
      @NotNull LoanerTextKind kind,
      @NotNull Collection<UUID> shipTypeIds,
      @NotNull LoanerTextView view) {
    for (UUID shipTypeId : shipTypeIds) {
      ShipType shipType = view.shipType(shipTypeId);
      if (shipType == null) {
        throw new LoanerTextMappingRefusedException(
            LoanerTextMappingRefusedException.Reason.UNKNOWN_SHIP_TYPE);
      }
      if (LoanerTextStatuses.rests(kind, shipType)) {
        throw new LoanerTextMappingRefusedException(
            LoanerTextMappingRefusedException.Reason.NOT_A_LOANER_TARGET);
      }
    }
    return Set.copyOf(shipTypeIds);
  }

  /**
   * Records an administrator's act on a text; the label is the article's text, the details the
   * kind, the ship types before and after, and the loaner totals of the text's own write.
   *
   * @param event the act
   * @param text the text after the act
   * @param previous the ship types it mapped to before
   * @param mapped the ship types it maps to after
   * @param loaners what the write did to the members' loaners
   */
  private void record(
      @NotNull AuditEventType event,
      @NotNull LoanerMatrixText text,
      @NotNull Set<UUID> previous,
      @NotNull Set<UUID> mapped,
      @NotNull LoanerGrantOutcome loaners) {
    AuditDetails details = AuditDetails.of("kind", text.getKind().name());
    if (!previous.isEmpty()) {
      details.with("from", ids(previous));
    }
    if (!mapped.isEmpty()) {
      details.with("to", ids(mapped));
    }
    auditRecorder.record(event, text.getId(), text.getText(), null, loaners.addTo(details));
  }

  /**
   * Joins ship type ids in a stable order.
   *
   * @param shipTypeIds the ids
   * @return the ids, sorted and comma-separated
   */
  private static @NotNull String ids(@NotNull Set<UUID> shipTypeIds) {
    return shipTypeIds.stream().map(UUID::toString).sorted().collect(Collectors.joining(","));
  }

  /**
   * Loads the text a write edits.
   *
   * @param id the text
   * @return the managed text with its mapping
   */
  private @NotNull LoanerMatrixText require(@NotNull UUID id) {
    return Entities.require(texts.findById(id), "Loaner text not found");
  }
}
