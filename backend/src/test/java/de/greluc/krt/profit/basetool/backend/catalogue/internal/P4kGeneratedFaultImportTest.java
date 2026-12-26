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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Whatever is wrong with one value of the export, a run ends, keeps what it cannot read and names
 * it, and its preview tells what the APPLY does (REQ-P4K-003). The faults come from {@link
 * P4kCellFaults}: every place of a catalogue that states every value the model holds, changed in
 * every way its type allows. {@link P4kFaultReader} reads each of them, and the model has to name
 * each value it lacks. An import tries one fault per {@link Case#mark}, so every way from the model
 * into the database; {@link P4kFaultVerdict} tells what it may do. Faults that change different
 * parts of the model share an import; one that changes what it must not is halved until the fault
 * stands alone. What the mass guard holds does not count: the preview asks what the APPLY was told.
 * Nor does a ship created for a pledge: its preview reads the stored codes of the manufacturers.
 */
@SpringBootTest
@Transactional
class P4kGeneratedFaultImportTest {

  /** The savepoint every import is rolled back to. */
  private static final String SAVEPOINT = "imported";

  /** A time a report line states. */
  private static final Pattern TIME = Pattern.compile("\\d{4}-\\d\\d-\\d\\dT[\\d:.]+Z?");

  /** How many report lines a failure shows. */
  private static final int SHOWN = 3;

  /** After how many failures the test stops to look for more. */
  private static final int MOST_FAILURES = 10;

  /** Fewer faults than a catalogue that states every value has. */
  private static final int FAULTS = 9_000;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  /** The valid catalogue, changed and put back for each import. */
  private final ObjectNode root = new P4kFaultCatalogue().tree();

  /** What the valid catalogue stores. */
  private P4kStoredRows stored;

  /** The records the valid catalogue stores nothing of. */
  private Set<UUID> unstored;

  /** The lines a further import of the valid catalogue reports. */
  private Set<String> reported;

  /**
   * What the preview and the APPLY of a catalogue report.
   *
   * @param previewed the lines of the preview
   * @param applied the lines of the APPLY
   * @param rows the rows of the APPLY
   */
  private record Reports(
      @NotNull List<String> previewed,
      @NotNull List<String> applied,
      @NotNull List<P4kImportChange> rows) {}

  @Test
  void oneBadValue_neitherEndsARun_norReplacesAStoredValueUnseen() {
    importValid();
    P4kFaultReader.Readings readings = P4kFaultReader.read(root, unstored);
    List<Case> untold = P4kFaultVerdict.untold(readings.cases());
    List<Case> overlooked = P4kFaultVerdict.overlooked(readings);
    List<String> failures = new ArrayList<>();

    for (List<Case> bundle : P4kFaultPlan.bundles(readings.cases(), unstored)) {
      if (failures.size() < MOST_FAILURES) {
        search(bundle, true, failures);
      }
    }

    assertThat(readings.cases()).hasSizeGreaterThan(FAULTS);
    assertThat(P4kModelValues.unstated(root)).as("what no record states").isEmpty();
    assertThat(readings.ended()).as("what ends the reading").isEmpty();
    assertThat(untold).as("what the model does not name").isEmpty();
    assertThat(overlooked).as("what the reader passes over").isEmpty();
    assertThat(failures).as("what an import must not do").isEmpty();
  }

  /**
   * Imports a bundle and halves it until each fault that fails stands alone.
   *
   * @param bundle the faults
   * @param whole whether the bundle is no part of a halved one, whose report was read before
   * @param found receives what went wrong with each
   */
  private void search(@NotNull List<Case> bundle, boolean whole, @NotNull List<String> found) {
    List<String> failures = failures(bundle, whole, found);
    if (failures.isEmpty()) {
      return;
    }
    if (bundle.size() == 1) {
      failures.forEach(failure -> found.add(bundle.getFirst() + ": " + failure));
      return;
    }
    int before = found.size();
    int half = bundle.size() / 2;
    search(bundle.subList(0, half), false, found);
    search(bundle.subList(half, bundle.size()), false, found);
    if (found.size() == before) {
      found.add("only together: " + bundle + ": " + failures);
    }
  }

  /** Applies the valid catalogue twice and remembers what it stores and what it reports. */
  private void importValid() {
    byte[] export = P4kTestCatalogues.bytes(root);
    new P4kImportRuns(service, jobRepository).apply(export, true, true);
    entityManager.flush();
    jdbc.execute("SAVEPOINT " + SAVEPOINT);
    stored = new P4kStoredRows(jdbc);
    Reports again = run(export);
    reported =
        again.rows().stream().map(P4kGeneratedFaultImportTest::line).collect(Collectors.toSet());
    unstored =
        again.rows().stream()
            .filter(row ->
                row.getChangeType() == P4kChangeType.UNMATCHED
                    || P4kReviewReason.SEEDED_NOT_CREATABLE.name().equals(row.getFieldName()))
            .map(P4kImportChange::getGuid)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    stored.ignoreMoved();
    rollBack();
  }

  /**
   * Previews an export and applies what the preview showed.
   *
   * @param export the export
   * @return what both report
   */
  @NotNull
  private Reports run(byte @NotNull [] export) {
    P4kImportRuns runs = new P4kImportRuns(service, jobRepository);
    P4kImportService.P4kPreview preview = runs.previewWithReport(export);
    P4kImportResultDto result = runs.applyShown(export, preview.result());
    entityManager.flush();
    List<P4kImportChange> rows = P4kImportRuns.report(changeRepository, result.runId());
    Set<P4kKind> held =
        preview.changes().stream()
            .filter(change -> change.getChangeType() == P4kChangeType.SWEEP_SKIPPED)
            .map(P4kImportChange::getKind)
            .collect(Collectors.toSet());
    return new Reports(foreseen(preview.changes(), held), foreseen(rows, held), rows);
  }

  private void rollBack() {
    jdbc.execute("ROLLBACK TO SAVEPOINT " + SAVEPOINT);
    entityManager.clear();
  }

  @NotNull
  private static List<String> foreseen(
      @NotNull List<P4kImportChange> changes, @NotNull Set<P4kKind> held) {
    return changes.stream()
        .filter(change ->
            switch (change.getChangeType()) {
              case SWEEP_SKIPPED -> false;
              case VANISHED -> !held.contains(change.getKind());
              default -> change.getKind() != P4kKind.SHIP_PLEDGE;
            })
        .map(P4kGeneratedFaultImportTest::line)
        .sorted()
        .toList();
  }

  @NotNull
  private static String line(@NotNull P4kImportChange change) {
    String line =
        "%s %s %s %s %s %s -> %s"
            .formatted(
                change.getKind(),
                change.getChangeType(),
                Objects.toString(change.getGuid(), ""),
                Objects.toString(change.getClassName(), ""),
                Objects.toString(change.getFieldName(), ""),
                Objects.toString(change.getOldValue(), ""),
                Objects.toString(change.getNewValue(), ""));
    return TIME.matcher(line).replaceAll("<time>");
  }

  /**
   * Imports the catalogue with some changed values.
   *
   * @param cases the changed values, all with the same effect
   * @param whole whether to tell which of them the report does not name
   * @param unnamed receives those the report does not name
   * @return what else went wrong, which any of them may have done
   */
  @NotNull
  private List<String> failures(
      @NotNull List<Case> cases, boolean whole, @NotNull List<String> unnamed) {
    byte[] export = changed(cases);
    Reports reports;
    try {
      reports = run(export);
    } catch (RuntimeException e) {
      TestTransaction.flagForRollback();
      TestTransaction.end();
      TestTransaction.start();
      importValid();
      return List.of("the run ends with " + P4kFaultPlan.cause(e));
    }
    List<String> failures = new ArrayList<>();
    if (!reports.previewed().equals(reports.applied())) {
      failures.add(
          "the preview alone reports %s, the APPLY alone %s"
              .formatted(
                  shown(without(reports.previewed(), reports.applied())),
                  shown(without(reports.applied(), reports.previewed()))));
    }
    List<P4kImportChange> own =
        reports.rows().stream().filter(row -> !reported.contains(line(row))).toList();
    if (whole) {
      P4kFaultVerdict.unnamed(cases, own)
          .forEach(one -> unnamed.add(one + ": the report does not name it, " + named(one, own)));
    }
    failures.addAll(P4kFaultVerdict.forbidden(cases, own, stored.differences()));
    rollBack();
    return failures;
  }

  /** The rows of the records a fault is in. */
  @NotNull
  private static String named(@NotNull Case one, @NotNull List<P4kImportChange> rows) {
    return shown(
        rows.stream()
            .filter(row -> row.getGuid() == null || one.owners().contains(row.getGuid()))
            .map(P4kGeneratedFaultImportTest::line)
            .toList());
  }

  private byte @NotNull [] changed(@NotNull List<Case> cases) {
    List<JsonNode> before =
        cases.stream()
            .map(one -> P4kCellFaults.change(root, one.pointer(), one.fault().change()))
            .toList();
    byte[] export = P4kTestCatalogues.bytes(root);
    for (int index = 0; index < cases.size(); index++) {
      JsonNode value = before.get(index);
      P4kCellFaults.change(root, cases.get(index).pointer(), _ -> value);
    }
    return export;
  }

  @NotNull
  private static List<String> without(@NotNull List<String> lines, @NotNull List<String> others) {
    List<String> left = new ArrayList<>(lines);
    others.forEach(left::remove);
    return left;
  }

  @NotNull
  private static String shown(@NotNull Collection<String> lines) {
    return lines.stream().limit(SHOWN).map(P4kFaultPlan::shorten).toList()
        + (lines.size() > SHOWN ? " and " + (lines.size() - SHOWN) + " more" : "");
  }
}
