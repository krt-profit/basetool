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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellFaults.Fault;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kFaultPlan.Case;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/**
 * Whatever other usable value takes the place of one of the export, a run ends, stores no value but
 * this one, loses none unseen, and its preview tells what the APPLY does (REQ-P4K-003). The values
 * are those of {@link P4kGeneratedFaultImportTest}.
 */
class P4kGeneratedValueImportTest extends P4kFaultImports {

  /** Fewer values than a catalogue that states every value can have otherwise. */
  private static final int VALUES = 3_500;

  @Test
  void anotherUsableValue_replacesNoValueButItsOwn() {
    List<Case> values =
        read(Fault::mayReplace).cases().stream().filter(Predicate.not(Case::keeps)).toList();

    List<String> failures = failures(values);

    assertThat(values).hasSizeGreaterThan(VALUES);
    assertThat(failures).as("what an import must not do").isEmpty();
  }
}
