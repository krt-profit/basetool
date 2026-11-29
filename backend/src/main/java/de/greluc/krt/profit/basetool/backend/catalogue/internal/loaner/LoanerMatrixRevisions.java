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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncSourceSystem;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps every revision of the RSI loaner article, registers its texts and reports what a new one
 * adds and drops against the revision before it (REQ-HANGAR-023, REQ-HANGAR-027).
 *
 * <p>A revision is a period of one content hash: a read whose body hashes like the newest revision
 * only confirms it. The writers run inside the read's attempt, under the {@code SyncCoordinator}
 * lock, so no two of them race.
 */
@Service
@RequiredArgsConstructor
public class LoanerMatrixRevisions {

  private final LoanerMatrixRevisionRepository revisions;
  private final LoanerMatrixRowRepository rows;
  private final SyncReportService report;
  private final LoanerMatrixTextRegistry textRegistry;

  /**
   * Reads the {@code ETag} a conditional read sends.
   *
   * @return the newest revision's {@code ETag}, or {@code null} before the first kept read or when
   *     its response carried none
   */
  @Transactional(readOnly = true)
  public @Nullable String latestEtag() {
    return revisions
        .findFirstByOrderByFirstReadAtDesc()
        .map(LoanerMatrixRevision::getEtag)
        .orElse(null);
  }

  /**
   * Records a {@code 304}: the newest revision was read again.
   *
   * @param readAt when the read ran
   * @return the unchanged outcome naming the newest revision
   * @throws LoanerArticleReadException when no revision is kept, so the {@code 304} answered a read
   *     that sent no {@code ETag}
   */
  @Transactional
  public @NotNull LoanerMatrixReadResultDto confirmUnchanged(@NotNull Instant readAt) {
    LoanerMatrixRevision latest =
        revisions
            .findFirstByOrderByFirstReadAtDesc()
            .orElseThrow(() ->
                new LoanerArticleReadException(
                    "The RSI loaner article answered 304 although no revision is kept", null));
    latest.setLastReadAt(readAt);
    return unchanged(latest);
  }

  /**
   * Keeps a parsed body as a new revision, or confirms the newest one when the body hashes the
   * same.
   *
   * @param fetched the article as read; its body is the one {@code parsed} came from
   * @param parsed the body's rows and stamp line
   * @param readAt when the read ran
   * @param runId the read's attempt, stamped on its sync-report findings
   * @return the new revision, or the unchanged outcome naming the confirmed one
   */
  @Transactional
  public @NotNull LoanerMatrixReadResultDto keep(
      @NotNull LoanerArticleResponse.Fetched fetched,
      @NotNull LoanerMatrixParse.Parsed parsed,
      @NotNull Instant readAt,
      @NotNull UUID runId) {
    String body = Objects.requireNonNull(fetched.body(), "a parsed article has a body");
    String hash = sha256(body);
    Optional<LoanerMatrixRevision> latest = revisions.findFirstByOrderByFirstReadAtDesc();
    if (latest.isPresent() && latest.get().getContentHash().equals(hash)) {
      LoanerMatrixRevision same = latest.get();
      same.setLastReadAt(readAt);
      if (fetched.etag() != null) {
        same.setEtag(fetched.etag());
      }
      return unchanged(same);
    }
    LoanerMatrixRevision revision = new LoanerMatrixRevision();
    revision.setFirstReadAt(readAt);
    revision.setLastReadAt(readAt);
    revision.setArticleUpdatedAt(fetched.updatedAt());
    revision.setStamp(parsed.stamp());
    revision.setEtag(fetched.etag());
    revision.setContentHash(hash);
    revision.setRawBody(body);
    revision.setRowCount(parsed.rows().size());
    revision = revisions.save(revision);
    rows.saveAll(rowsOf(revision.getId(), parsed.rows()));
    textRegistry.register(parsed.rows());
    List<LoanerMatrixRowText> before =
        latest
            .map(previous ->
                rows.findByRevisionIdOrderByPosition(previous.getId()).stream()
                    .map(LoanerMatrixRow::text)
                    .toList())
            .orElse(List.of());
    reportChanges(runId, before, parsed.rows());
    return new LoanerMatrixReadResultDto(
        LoanerMatrixReadOutcome.NEW_REVISION,
        revision.getId(),
        revision.getStamp(),
        revision.getRowCount());
  }

  /**
   * Records why a read was refused; the revisions stay as they are.
   *
   * @param runId the read's attempt
   * @param reason the shape rule the body broke
   */
  @Transactional
  public void reportReshaped(@NotNull UUID runId, @NotNull LoanerMatrixReshape reason) {
    report.logRsiEvent(
        runId, SyncEventType.LOANER_MATRIX_RESHAPED, null, "reason=" + reason.name());
    report.pruneRuns(SyncSourceSystem.RSI);
  }

  private void reportChanges(
      @NotNull UUID runId,
      @NotNull List<LoanerMatrixRowText> before,
      @NotNull List<LoanerMatrixRowText> after) {
    List<LoanerMatrixRowText> added = without(after, before);
    List<LoanerMatrixRowText> dropped = without(before, after);
    for (LoanerMatrixRowText row : added) {
      report.logRsiEvent(runId, SyncEventType.LOANER_ROW_ADDED, row.shipText(), detail(row));
    }
    for (LoanerMatrixRowText row : dropped) {
      report.logRsiEvent(runId, SyncEventType.LOANER_ROW_DROPPED, row.shipText(), detail(row));
    }
    report.logRsiEvent(
        runId,
        SyncEventType.SYNC_RUN_SUMMARY,
        null,
        "rows=" + after.size() + ";added=" + added.size() + ";dropped=" + dropped.size());
    report.pruneRuns(SyncSourceSystem.RSI);
  }

  /**
   * Lists the rows of {@code rows} that {@code other} does not hold, counting duplicates.
   *
   * @param rows the rows to keep in their order
   * @param other the rows to take away
   * @return the rows only {@code rows} holds
   */
  private static @NotNull List<LoanerMatrixRowText> without(
      @NotNull List<LoanerMatrixRowText> rows, @NotNull List<LoanerMatrixRowText> other) {
    Map<LoanerMatrixRowText, Integer> remaining = new HashMap<>();
    other.forEach(row -> remaining.merge(row, 1, Integer::sum));
    List<LoanerMatrixRowText> only = new ArrayList<>();
    for (LoanerMatrixRowText row : rows) {
      Integer left = remaining.get(row);
      if (left == null) {
        only.add(row);
      } else if (left == 1) {
        remaining.remove(row);
      } else {
        remaining.put(row, left - 1);
      }
    }
    return only;
  }

  private static @NotNull String detail(@NotNull LoanerMatrixRowText row) {
    return "loaners=" + String.join(", ", row.loanerTexts()) + ";marked=" + row.marked();
  }

  private static @NotNull List<LoanerMatrixRow> rowsOf(
      @NotNull UUID revisionId, @NotNull List<LoanerMatrixRowText> texts) {
    List<LoanerMatrixRow> stored = new ArrayList<>(texts.size());
    for (int position = 0; position < texts.size(); position++) {
      LoanerMatrixRowText text = texts.get(position);
      LoanerMatrixRow row = new LoanerMatrixRow();
      row.setRevisionId(revisionId);
      row.setPosition(position);
      row.setShipText(text.shipText());
      row.setMarked(text.marked());
      row.setLoanerTexts(new ArrayList<>(text.loanerTexts()));
      stored.add(row);
    }
    return stored;
  }

  private static @NotNull LoanerMatrixReadResultDto unchanged(
      @NotNull LoanerMatrixRevision revision) {
    return new LoanerMatrixReadResultDto(
        LoanerMatrixReadOutcome.UNCHANGED,
        revision.getId(),
        revision.getStamp(),
        revision.getRowCount());
  }

  private static @NotNull String sha256(@NotNull String body) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("Every Java runtime provides SHA-256", missing);
    }
  }
}
