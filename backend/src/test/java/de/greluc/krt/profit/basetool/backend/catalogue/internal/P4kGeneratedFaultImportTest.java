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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Whatever is wrong with one value of the export, a run ends, keeps what it cannot read and names
 * it, and its preview tells what the APPLY does (REQ-P4K-003). The faults come from {@link
 * P4kCellFaults}: every place of a catalogue that states every value the model holds, changed in
 * every way its type allows. {@link P4kFaultReader} reads each of them, and the model has to name
 * each value it lacks. {@link P4kGeneratedValueImportTest} imports the faults another usable value
 * comes of, this test the others.
 */
class P4kGeneratedFaultImportTest extends P4kFaultImports {

  /** Fewer faults than a catalogue that states every value has. */
  private static final int FAULTS = 9_000;

  @Test
  void oneBadValue_neitherEndsARun_norReplacesAStoredValueUnseen() {
    P4kFaultReader.Readings readings = read(_ -> true);
    List<Case> untold = P4kFaultVerdict.untold(readings.cases());
    List<Case> overlooked = P4kFaultVerdict.overlooked(readings);

    List<String> failures = failures(readings.cases().stream().filter(Case::keeps).toList());

    assertThat(readings.cases()).hasSizeGreaterThan(FAULTS);
    assertThat(unstated()).as("what no record states").isEmpty();
    assertThat(readings.ended()).as("what ends the reading").isEmpty();
    assertThat(untold).as("what the model does not name").isEmpty();
    assertThat(overlooked).as("what the reader passes over").isEmpty();
    assertThat(failures).as("what an import must not do").isEmpty();
  }
}
