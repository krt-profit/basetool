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

package de.greluc.krt.profit.basetool.backend.privacy.api;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.RoleAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.platform.api.PersonMentionSource.Target;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds every mention of a name across the application's free-text columns, to serve Art. 16 and
 * Art. 17 requests (REQ-SEC-060). ADMIN only.
 *
 * <p>Case-insensitive substring match in one {@code UNION ALL} statement, bounded by a minimum term
 * length of {@value #MIN_TERM_LENGTH}, {@value #PER_TARGET_LIMIT} rows per column and {@value
 * #TOTAL_LIMIT} rows overall; truncation is reported to the caller.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PersonSearchService {

  /** Shortest search term accepted; below this the result is noise rather than an answer. */
  public static final int MIN_TERM_LENGTH = 3;

  /** Rows returned per searched column. */
  public static final int PER_TARGET_LIMIT = 25;

  /** Rows returned in total. */
  public static final int TOTAL_LIMIT = 300;

  /** Characters of surrounding text kept per hit, so an admin can judge it without opening it. */
  private static final int SNIPPET_LENGTH = 200;

  /**
   * How many characters of the value precede the match in a snippet.
   *
   * <p>A quarter of the window, so the name appears near the start of what the admin reads while
   * still carrying the sentence it sits in -- which is what tells them whether the mention is the
   * person they mean.
   */
  private static final int SNIPPET_CONTEXT = 50;

  /**
   * Identifier shape the registry is allowed to contain. The table and column names are
   * interpolated into SQL — they cannot be bound as parameters — so they are validated against this
   * before a statement is built, even though they come from a compile-time constant list. Defence
   * in depth against a future edit that pastes something else into the registry.
   */
  private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-z_][a-z0-9_]{0,62}$");

  private final AuditRecorder auditRecorder;
  private final PersonMentionRegistry mentionRegistry;
  private final WithheldMentions withheldMentions;

  private final EntityManager entityManager;

  /**
   * The outcome of one search.
   *
   * @param hits the matches, in registry order (member record first, audit trails last)
   * @param truncated whether the overall cap was reached
   * @param cappedColumns the columns that hit the per-column cap, as {@code table.column}
   */
  public record PersonSearchResult(
      List<PersonSearchHitDto> hits, boolean truncated, List<String> cappedColumns) {}

  /**
   * Searches every registered free-text column for the term, case-insensitively.
   *
   * @param term the name to look for; matched as a substring anywhere in the column
   * @return the hits and whether the result was truncated
   * @throws IllegalArgumentException when the term is shorter than {@link #MIN_TERM_LENGTH} after
   *     trimming
   */
  @Transactional(readOnly = true)
  public @NotNull PersonSearchResult search(@NotNull String term) {
    String trimmed = term.trim();
    if (trimmed.length() < MIN_TERM_LENGTH) {
      throw new IllegalArgumentException(
          "A person search needs at least " + MIN_TERM_LENGTH + " characters");
    }

    Query query = entityManager.createNativeQuery(buildSql());
    query.setParameter("term", LikePatterns.contains(trimmed));
    query.setParameter("term_plain", trimmed);
    query.setMaxResults(TOTAL_LIMIT + 1 + mentionRegistry.targets().size());

    List<?> rows = query.getResultList();
    boolean truncated = rows.size() > TOTAL_LIMIT;
    List<PersonSearchHitDto> hits = new ArrayList<>();
    Map<String, Integer> perColumn = new LinkedHashMap<>();
    Set<String> capped = new LinkedHashSet<>();

    for (Object row : rows.subList(0, Math.min(rows.size(), TOTAL_LIMIT))) {
      Object[] cells = (Object[]) row;
      String column = cells[1] + "." + cells[2];
      int seen = perColumn.merge(column, 1, Integer::sum);
      if (seen > PER_TARGET_LIMIT) {
        capped.add(column);
        continue;
      }
      hits.add(
          new PersonSearchHitDto(
              (String) cells[0],
              (String) cells[1],
              (String) cells[2],
              cells[3] == null ? null : String.valueOf(cells[3]),
              (String) cells[4],
              (String) cells[5],
              null));
    }
    log.info(
        "Person search returned {} hit(s) across {} column(s){}{}",
        hits.size(),
        mentionRegistry.targets().size(),
        truncated ? " (truncated)" : "",
        capped.isEmpty() ? "" : " (" + capped.size() + " column(s) capped)");
    return new PersonSearchResult(withheldMentions.named(hits), truncated, List.copyOf(capped));
  }

  /**
   * Appends the audit row for one performed search (REQ-SEC-060, REQ-AUDIT-001) in its own writable
   * transaction. The row records the term's length and the hit count, never the term.
   *
   * @param term the term that was searched, used only for its trimmed length
   * @param result what the search returned, used only for its hit count and truncation flag
   */
  @Transactional
  public void recordSearch(@NotNull String term, @NotNull PersonSearchResult result) {
    auditRecorder.record(
        RoleAuditEventType.PERSON_SEARCH_PERFORMED,
        null,
        null,
        null,
        AuditDetails.of("termLength", term.trim().length())
            .with("hits", result.hits().size())
            .with("truncated", result.truncated()));
  }

  /**
   * Assembles one {@code UNION ALL} statement over the registry, with a {@code LIMIT} per branch.
   *
   * @return the SQL, with {@code :term} left to be bound
   */
  private @NotNull String buildSql() {
    List<Target> targets = mentionRegistry.targets();
    StringBuilder sql = new StringBuilder(targets.size() * 220);
    boolean first = true;
    for (Target t : targets) {
      requireSafeIdentifier(t.table());
      requireSafeIdentifier(t.column());
      requireSafeIdentifier(t.idColumn());
      if (!first) {
        sql.append(" UNION ALL ");
      }
      first = false;
      sql.append("(SELECT ")
          .append(quote(t.area()))
          .append(" AS area, ")
          .append(quote(t.table()))
          .append(" AS src_table, ")
          .append(quote(t.column()))
          .append(" AS src_column, ")
          .append("CAST(")
          .append(t.idColumn())
          .append(" AS text) AS row_id, ")
          .append(snippet(t))
          .append(" AS snippet, ")
          .append(t.linkKind() == null ? "CAST(NULL AS text)" : quote(t.linkKind().name()))
          .append(" AS link_kind")
          .append(" FROM ")
          .append(t.table())
          .append(" WHERE ")
          .append(t.column())
          .append(" ILIKE :term")
          .append(" ORDER BY ")
          .append(t.idColumn())
          .append(" LIMIT ")
          .append(PER_TARGET_LIMIT + 1)
          .append(')');
    }
    sql.append(" ORDER BY area, src_table, src_column, row_id");
    return sql.toString();
  }

  /**
   * Builds the expression for the text a hit shows.
   *
   * @param target the searched column
   * @return the window around the match, or a null when the text is withheld
   */
  private static @NotNull String snippet(@NotNull Target target) {
    if (target.textWithheld()) {
      return "CAST(NULL AS text)";
    }
    return "substring(%1$s, greatest(1, position(lower(:term_plain) in lower(%1$s)) - %2$d), %3$d)"
        .formatted(target.column(), SNIPPET_CONTEXT, SNIPPET_LENGTH);
  }

  /**
   * Rejects an identifier the registry should never contain.
   *
   * @param identifier a table or column name from the registry
   * @throws IllegalStateException when it is not a plain lower-case SQL identifier
   */
  private static void requireSafeIdentifier(@NotNull String identifier) {
    if (!SAFE_IDENTIFIER.matcher(identifier).matches()) {
      throw new IllegalStateException(
          "A person-mention source declares an identifier that is not a plain SQL name: "
              + identifier);
    }
  }

  /**
   * Renders a registry constant as a SQL string literal, doubling any apostrophe.
   *
   * @param value the literal
   * @return the quoted literal
   */
  private static @NotNull String quote(@NotNull String value) {
    return "'" + value.replace("'", "''") + "'";
  }
}
