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
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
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
 * Whatever is wrong with one value of the export, a run ends, keeps what it cannot read, and its
 * preview tells what the APPLY does (REQ-P4K-003). The faults come from {@link P4kCellFaults}:
 * every place the reader reads, changed in every way its type allows. Faults the reader makes the
 * same of count once, and faults that change different parts of the model share an import; one that
 * fails is halved until the fault stands alone. The mass guard's line does not count: the preview
 * asks what the APPLY was told.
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
  private static final int MOST_FAILURES = 200;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private final P4kFaultPlan plan = new P4kFaultPlan();

  /** The valid catalogue, changed and put back for each import. */
  private final ObjectNode root = plan.root();

  /** What the valid catalogue stores. */
  private P4kStoredRows stored;

  /** What a further import of the valid catalogue reports. */
  private Set<String> reported;

  /**
   * What the preview and the APPLY of a catalogue report.
   *
   * @param previewed the lines of the preview
   * @param applied the lines of the APPLY
   */
  private record Reports(@NotNull List<String> previewed, @NotNull List<String> applied) {}

  @Test
  void oneBadValue_neitherEndsARun_norReplacesAStoredValueUnseen() {
    List<String> failures = new ArrayList<>();
    List<Case> cases = plan.cases(failures);
    importValid();

    for (List<Case> bundle : P4kFaultPlan.bundles(cases)) {
      if (failures.size() < MOST_FAILURES) {
        search(bundle, failures);
      }
    }

    assertThat(cases).hasSizeGreaterThan(1_000);
    assertThat(failures).as("%d of %d faults", failures.size(), cases.size()).isEmpty();
  }

  /**
   * Imports a bundle and halves it until each fault that fails stands alone.
   *
   * @param bundle the faults
   * @param found receives what went wrong with each
   */
  private void search(@NotNull List<Case> bundle, @NotNull List<String> found) {
    List<String> failures = failures(bundle);
    if (failures.isEmpty()) {
      return;
    }
    if (bundle.size() == 1) {
      failures.forEach(failure -> found.add(bundle.getFirst() + ": " + failure));
      return;
    }
    int before = found.size();
    int half = bundle.size() / 2;
    search(bundle.subList(0, half), found);
    search(bundle.subList(half, bundle.size()), found);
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
    reported = new HashSet<>(run(export).applied());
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
    return new Reports(
        lines(preview.changes()), lines(P4kImportRuns.report(changeRepository, result.runId())));
  }

  private void rollBack() {
    jdbc.execute("ROLLBACK TO SAVEPOINT " + SAVEPOINT);
    entityManager.clear();
  }

  @NotNull
  private static List<String> lines(@NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .filter(change -> change.getChangeType() != P4kChangeType.SWEEP_SKIPPED)
        .map(P4kGeneratedFaultImportTest::line)
        .map(line -> TIME.matcher(line).replaceAll("<time>"))
        .sorted()
        .toList();
  }

  @NotNull
  private static String line(@NotNull P4kImportChange change) {
    return "%s %s %s %s %s -> %s"
        .formatted(
            change.getKind(),
            change.getChangeType(),
            Objects.toString(change.getClassName(), ""),
            Objects.toString(change.getFieldName(), ""),
            Objects.toString(change.getOldValue(), ""),
            Objects.toString(change.getNewValue(), ""));
  }

  /**
   * Imports the catalogue with some changed values.
   *
   * @param cases the changed values, all with the same effect
   * @return what went wrong
   */
  @NotNull
  private List<String> failures(@NotNull List<Case> cases) {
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
    Set<String> unknown =
        reports.applied().stream()
            .filter(line -> line.contains(" " + P4kChangeType.UNKNOWN_VALUE + " "))
            .filter(line -> !reported.contains(line))
            .collect(Collectors.toCollection(TreeSet::new));
    stored
        .lost(cases.getFirst().effect(), !unknown.isEmpty())
        .forEach(lost -> failures.add(lost + ", reported " + shown(unknown)));
    rollBack();
    return failures;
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
