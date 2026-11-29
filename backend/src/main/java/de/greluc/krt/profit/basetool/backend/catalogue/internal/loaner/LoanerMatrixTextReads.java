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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the texts of the loaner matrix for the page „Loaner-Matrix" (REQ-HANGAR-027…029): every
 * text with its state for the tab „Texte", the open texts of a revision for the tab „Revisionen",
 * and the ship types the type picker offers.
 */
@Service
@RequiredArgsConstructor
public class LoanerMatrixTextReads {

  /** Most ship types the type picker lists for one query, the combobox's own cap. */
  public static final int MAX_OPTIONS = 50;

  private final LoanerMatrixTextRepository texts;
  private final LoanerMatrixRevisionRepository revisions;
  private final LoanerMatrixRowRepository rows;
  private final ShipTypeRepository shipTypes;

  /**
   * Reads every text with its mapping, proposal and state, and the counts per state.
   *
   * @return the tab „Texte"
   */
  @Transactional(readOnly = true)
  public @NotNull LoanerMatrixTextsDto texts() {
    LoanerTextView view = LoanerTextView.of(shipTypes.findAll());
    List<LoanerMatrixTextDto> all =
        texts.findAllWithShipTypes().stream()
            .sorted(LoanerTextView.TEXT_ORDER)
            .map(view::toDto)
            .toList();
    return new LoanerMatrixTextsDto(revisions.count(), counts(all), all);
  }

  /**
   * Reads how many texts the matrix holds.
   *
   * @return the number of distinct texts of the kept revisions
   */
  @Transactional(readOnly = true)
  public long count() {
    return texts.count();
  }

  /**
   * Lists the ship types the type picker offers a text of a kind: every ship type to a ship text,
   * only the flight-ready game types to a loaner text, hidden ones included.
   *
   * @param kind the cell the text comes from
   * @param query the part of the name typed, ignoring case; blank or {@code null} for any
   * @return the matching ship types by name, at most {@value #MAX_OPTIONS}
   */
  @Transactional(readOnly = true)
  public @NotNull List<LoanerShipTypeOptionDto> shipTypeOptions(
      @NotNull LoanerTextKind kind, @Nullable String query) {
    String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
    return shipTypes.findAll().stream()
        .filter(shipType -> kind == LoanerTextKind.SHIP || LoanerTargets.qualifies(shipType))
        .filter(shipType ->
            needle.isEmpty() || shipType.getName().toLowerCase(Locale.ROOT).contains(needle))
        .sorted(Comparator.comparing(ShipType::getName, String.CASE_INSENSITIVE_ORDER))
        .limit(MAX_OPTIONS)
        .map(shipType -> new LoanerShipTypeOptionDto(shipType.getId(), shipType.getName()))
        .toList();
  }

  /**
   * Reads the open texts of a revision in the order the article writes them: each row's ship text,
   * then its loaner texts.
   *
   * @param revisionId the revision
   * @return the revision's distinct texts that wait for a confirmation
   */
  @Transactional(readOnly = true)
  public @NotNull List<LoanerMatrixTextDto> openTextsOf(@NotNull UUID revisionId) {
    Map<Key, LoanerMatrixText> open =
        texts.findAllWithShipTypes().stream()
            .filter(text -> text.getResolution() == LoanerTextResolution.OPEN)
            .collect(Collectors.toMap(Key::of, Function.identity()));
    if (open.isEmpty()) {
      return List.of();
    }
    List<LoanerMatrixText> ordered = new ArrayList<>();
    for (LoanerMatrixRow row : rows.findByRevisionIdOrderByPosition(revisionId)) {
      take(open, new Key(LoanerTextKind.SHIP, row.getShipText()), ordered);
      row.getLoanerTexts()
          .forEach(loaner -> take(open, new Key(LoanerTextKind.LOANER, loaner), ordered));
    }
    if (ordered.isEmpty()) {
      return List.of();
    }
    LoanerTextView view = LoanerTextView.of(shipTypes.findAll());
    return ordered.stream().map(view::toDto).toList();
  }

  /**
   * Moves an open text into the ordered list the first time the revision names it.
   *
   * @param open the open texts not yet taken
   * @param key the text the revision names
   * @param ordered the open texts in the revision's order
   */
  private static void take(
      @NotNull Map<Key, LoanerMatrixText> open,
      @NotNull Key key,
      @NotNull List<LoanerMatrixText> ordered) {
    LoanerMatrixText text = open.remove(key);
    if (text != null) {
      ordered.add(text);
    }
  }

  /**
   * Counts the texts per state.
   *
   * @param all every text
   * @return the counts
   */
  private static @NotNull LoanerTextCountsDto counts(@NotNull List<LoanerMatrixTextDto> all) {
    Map<LoanerTextStatus, Long> byStatus =
        all.stream()
            .collect(Collectors.groupingBy(LoanerMatrixTextDto::status, Collectors.counting()));
    return new LoanerTextCountsDto(
        byStatus.getOrDefault(LoanerTextStatus.OPEN, 0L),
        byStatus.getOrDefault(LoanerTextStatus.CONFIRMED, 0L),
        byStatus.getOrDefault(LoanerTextStatus.IGNORED, 0L),
        byStatus.getOrDefault(LoanerTextStatus.RESTING, 0L));
  }

  /**
   * The identity of a text: its kind and its wording.
   *
   * @param kind the cell the text comes from
   * @param text the text as the article writes it
   */
  private record Key(@NotNull LoanerTextKind kind, @NotNull String text) {

    /**
     * Reads the key of a stored text.
     *
     * @param text the stored text
     * @return its key
     */
    static @NotNull Key of(@NotNull LoanerMatrixText text) {
      return new Key(text.getKind(), text.getText());
    }
  }
}
