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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportFailure;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kRejectionReason;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBuild;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kChangeNumber;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Orders a catalogue's Build against the applied runs: a PREVIEW or an APPLY of an older Build is
 * refused (REQ-P4K-004), and an APPLY of the newest applied run's Build only on the admin's
 * override (REQ-P4K-107). Each refusal is logged and counted.
 */
@Component
@RequiredArgsConstructor
public class P4kBuildOrder {

  private final P4kImportRunRepository runRepository;
  private final P4kRejections rejections;

  /**
   * What an APPLY may write under.
   *
   * @param changeNumber the Build's change number
   * @param reapplied whether the newest applied run already carries this Build, so the admin's
   *     override admitted it
   */
  public record Admission(long changeNumber, boolean reapplied) {}

  /**
   * Refuses a PREVIEW of a Build older than the newest applied run (REQ-P4K-004).
   *
   * @param build the catalogue's Build, past the gate's head rules
   * @throws P4kImportRefusedException when the Build is older; the refusal is logged and counted
   */
  public void refuseOlder(@NotNull P4kBuild build) {
    long changeNumber = changeNumber(build);
    Long highest = runRepository.findHighestChangeNumber().orElse(null);
    if (P4kBuildStanding.of(changeNumber, highest) == P4kBuildStanding.OLDER) {
      throw refusedOlder(changeNumber, Objects.requireNonNull(highest));
    }
  }

  /**
   * Admits an APPLY: refuses an older Build (REQ-P4K-004) and the newest applied run's Build
   * without the admin's override (REQ-P4K-107).
   *
   * @param build the catalogue's Build, past the gate's head rules
   * @param overrideAppliedBuild whether the admin ticked "apply this Build again"
   * @return the change number and whether the APPLY re-applies the newest run's Build
   * @throws P4kImportRefusedException when the Build is older, or already applied and not
   *     overridden; the refusal is logged and counted
   */
  @NotNull
  public Admission admit(@NotNull P4kBuild build, boolean overrideAppliedBuild) {
    long changeNumber = changeNumber(build);
    Long highest = runRepository.findHighestChangeNumber().orElse(null);
    return switch (P4kBuildStanding.of(changeNumber, highest)) {
      case NEWER -> new Admission(changeNumber, false);
      case OLDER -> throw refusedOlder(changeNumber, Objects.requireNonNull(highest));
      case ALREADY_APPLIED -> {
        if (!overrideAppliedBuild) {
          rejections.record(P4kRejectionReason.SAME_BUILD);
          throw new P4kImportRefusedException(
              P4kImportFailure.SAME_BUILD,
              "The catalogue's Build (change "
                  + changeNumber
                  + ") is the one the last applied run carries; apply it again only with the"
                  + " override.");
        }
        yield new Admission(changeNumber, true);
      }
    };
  }

  /**
   * Returns the run a finished preview's Build is compared with: the one with the highest change
   * number, applied last among equals (REQ-P4K-107).
   *
   * @return the newest applied run, empty before the first run
   */
  @NotNull
  public Optional<P4kImportRun> newestAppliedRun() {
    return runRepository.findFirstByOrderByChangeNumberDescAppliedAtDesc();
  }

  /**
   * Records and builds the refusal of an older Build.
   *
   * @param changeNumber the catalogue's change number
   * @param highest the highest applied change number
   * @return the exception to throw
   */
  @NotNull
  private P4kImportRefusedException refusedOlder(long changeNumber, long highest) {
    rejections.record(P4kRejectionReason.OLDER_BUILD);
    return new P4kImportRefusedException(
        P4kImportFailure.OLDER_BUILD,
        "The catalogue's Build (change "
            + changeNumber
            + ") is older than the last applied one (change "
            + highest
            + ").");
  }

  /**
   * Parses the change number of a Build that passed the gate, which requires it to be a decimal
   * integer.
   *
   * @param build the Build
   * @return the change number
   */
  private static long changeNumber(@NotNull P4kBuild build) {
    return Objects.requireNonNull(P4kChangeNumber.parse(build.changeNumber()));
  }
}
