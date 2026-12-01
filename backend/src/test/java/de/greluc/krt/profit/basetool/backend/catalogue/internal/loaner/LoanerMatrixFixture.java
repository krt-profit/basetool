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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Keeps loaner matrix revisions and resolves their texts for tests of other packages, through the
 * catalogue's own services, as a read and an administrator's mapping do.
 *
 * @param parser the article parser
 * @param revisions the revision keeper
 * @param texts the repository of the registered texts
 * @param mappings the mapping writes
 * @param applications the revision applications
 * @param entityManager the test's entity manager
 */
public record LoanerMatrixFixture(
    @NotNull LoanerMatrixParser parser,
    @NotNull LoanerMatrixRevisions revisions,
    @NotNull LoanerMatrixTextRepository texts,
    @NotNull LoanerTextMappings mappings,
    @NotNull LoanerMatrixApplications applications,
    @NotNull EntityManager entityManager) {

  /**
   * Removes every kept revision and text, which the matrix tests own between them, and builds the
   * fixture from the test's application context.
   *
   * @param context the test's application context, which holds the catalogue's services
   * @return a fixture over an empty matrix
   */
  public static @NotNull LoanerMatrixFixture reset(@NotNull ApplicationContext context) {
    JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    return new LoanerMatrixFixture(
        context.getBean(LoanerMatrixParser.class),
        context.getBean(LoanerMatrixRevisions.class),
        context.getBean(LoanerMatrixTextRepository.class),
        context.getBean(LoanerTextMappings.class),
        context.getBean(LoanerMatrixApplications.class),
        context.getBean(EntityManager.class));
  }

  /**
   * Builds the article body of a loaner table whose stamp names every ship text, so a body of other
   * rows reads as a new revision.
   *
   * @param rows the table's rows, each a ship text and its loaner cell
   * @return the article body as the RSI page serves it
   */
  public static @NotNull String article(@NotNull String[][] rows) {
    return "<p><strong>Last Updated: </strong>"
        + Arrays.stream(rows).map(row -> row[0]).collect(Collectors.joining(" "))
        + "</p><table><thead><tr><th>YOUR SHIP</th><th>OUR LOANER(S)</th></tr></thead><tbody>"
        + Arrays.stream(rows)
            .map(row -> "<tr><td>" + row[0] + "</td><td>" + row[1] + "</td></tr>")
            .collect(Collectors.joining())
        + "</tbody></table>";
  }

  /**
   * Names the pair of a granting ship type and its loaner type.
   *
   * @param ship the granting ship type
   * @param loaner the loaner type
   * @return the pair of their ids
   */
  public static @NotNull LoanerPair pair(@NotNull ShipType ship, @NotNull ShipType loaner) {
    return new LoanerPair(ship.getId(), loaner.getId());
  }

  /**
   * Keeps a revision read now; one whose texts are all resolved applies at once.
   *
   * @param rows the table's rows, each a ship text and its loaner cell
   * @return the kept revision's id
   */
  public @NotNull UUID keep(@NotNull String[][] rows) {
    String body = article(rows);
    return keep(body, parse(body));
  }

  /**
   * Keeps a revision read now and maps every text of it, the ship texts first and then the loaner
   * texts, each in the order the rows name them; the last mapping applies the revision unless it
   * waits past the half-rows threshold.
   *
   * @param rows the table's rows, each a ship text and its loaner cell
   * @param types the ship types each text of the rows maps to, by the text as the article writes it
   * @return the kept revision's id
   * @throws IllegalArgumentException if the texts of the rows and of the table differ
   */
  public @NotNull UUID apply(@NotNull String[][] rows, @NotNull Map<String, List<ShipType>> types) {
    String body = article(rows);
    LoanerMatrixParse.Parsed parsed = parse(body);
    Set<String> shipTexts =
        parsed.rows().stream()
            .map(LoanerMatrixRowText::shipText)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    Set<String> loanerTexts =
        parsed.rows().stream()
            .flatMap(row -> row.loanerTexts().stream())
            .collect(Collectors.toCollection(LinkedHashSet::new));
    Set<String> rowTexts = new HashSet<>(shipTexts);
    rowTexts.addAll(loanerTexts);
    if (!rowTexts.equals(types.keySet())) {
      throw new IllegalArgumentException(
          "The rows hold the texts " + rowTexts + " but the table maps " + types.keySet());
    }
    UUID revision = keep(body, parsed);
    shipTexts.forEach(text -> map(LoanerTextKind.SHIP, text, types.get(text)));
    loanerTexts.forEach(text -> map(LoanerTextKind.LOANER, text, types.get(text)));
    return revision;
  }

  private @NotNull LoanerMatrixParse.Parsed parse(@NotNull String body) {
    return (LoanerMatrixParse.Parsed) parser.parse(body);
  }

  private @NotNull UUID keep(@NotNull String body, @NotNull LoanerMatrixParse.Parsed parsed) {
    UUID run = UUID.randomUUID();
    Instant now = Instant.now();
    revisions.keep(
        new LoanerArticleResponse.Fetched("W/\"" + run + "\"", now, body), parsed, now, run);
    entityManager.flush();
    entityManager.clear();
    return (UUID)
        entityManager
            .createNativeQuery(
                "SELECT id FROM loaner_matrix_revision ORDER BY first_read_at DESC LIMIT 1")
            .getSingleResult();
  }

  /**
   * Maps a ship text to ship types.
   *
   * @param text the ship text as the article writes it
   * @param types the ship types
   */
  public void mapShip(@NotNull String text, @NotNull ShipType... types) {
    map(LoanerTextKind.SHIP, text, List.of(types));
  }

  /**
   * Maps a loaner text to ship types.
   *
   * @param text the loaner text as the article writes it
   * @param types the ship types
   */
  public void mapLoaner(@NotNull String text, @NotNull ShipType... types) {
    map(LoanerTextKind.LOANER, text, List.of(types));
  }

  /**
   * Sets a loaner text to ignore.
   *
   * @param text the loaner text as the article writes it
   */
  public void ignoreLoaner(@NotNull String text) {
    LoanerMatrixText stored = text(LoanerTextKind.LOANER, text);
    mappings.ignore(stored.getId(), stored.getVersion());
    entityManager.flush();
    entityManager.clear();
  }

  /**
   * Applies a revision that waits past the half-rows threshold.
   *
   * @param revisionId the revision
   */
  public void applyPastThreshold(@NotNull UUID revisionId) {
    applications.applyPastThreshold(revisionId);
    entityManager.flush();
    entityManager.clear();
  }

  private void map(
      @NotNull LoanerTextKind kind, @NotNull String text, @NotNull List<ShipType> types) {
    LoanerMatrixText stored = text(kind, text);
    mappings.map(stored.getId(), stored.getVersion(), types.stream().map(ShipType::getId).toList());
    entityManager.flush();
    entityManager.clear();
  }

  private @NotNull LoanerMatrixText text(@NotNull LoanerTextKind kind, @NotNull String text) {
    List<LoanerMatrixText> found = texts.findByKindAndTextIn(kind, List.of(text));
    return found.getFirst();
  }
}
