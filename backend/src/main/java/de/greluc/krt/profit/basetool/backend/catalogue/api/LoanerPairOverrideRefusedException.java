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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import java.io.Serial;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * Thrown when an administrator's override of a loaner pair breaks one of its entry checks
 * (REQ-HANGAR-038). Answers {@code 400} with code {@code CATALOGUE_LOANER_PAIR_OVERRIDE_REFUSED}.
 */
@Getter
public final class LoanerPairOverrideRefusedException extends DomainProblem {

  @Serial private static final long serialVersionUID = 1L;

  /** Which entry check the write broke. */
  private final Reason reason;

  /**
   * Creates the refusal; the message is the i18n key of the localized detail.
   *
   * @param reason which entry check the write broke
   */
  public LoanerPairOverrideRefusedException(@NotNull Reason reason) {
    super("problem.catalogue_loaner_pair_override_refused.detail");
    this.reason = reason;
  }

  /**
   * The status the refusal is answered with.
   *
   * @return {@code 400}
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return CatalogueProblemCode.CATALOGUE_LOANER_PAIR_OVERRIDE_REFUSED.status();
  }

  /**
   * The stable code of the refusal.
   *
   * @return {@code CATALOGUE_LOANER_PAIR_OVERRIDE_REFUSED}
   */
  @NotNull
  @Override
  public String code() {
    return CatalogueProblemCode.CATALOGUE_LOANER_PAIR_OVERRIDE_REFUSED.code();
  }

  /**
   * The label the handler's log line names the refusal by.
   *
   * @return {@code "Loaner pair override refused"}
   */
  @NotNull
  @Override
  public String logLabel() {
    return "Loaner pair override refused";
  }

  /** The entry checks of a pair override. */
  public enum Reason {

    /** A named ship type does not exist, or both sides name the same type. */
    UNKNOWN_PAIR,

    /** *Grant* names a granting type that is no concept ship. */
    NOT_A_CONCEPT_SHIP,

    /** *Grant* names a loaner type that is no flight-ready game type. */
    NOT_A_LOANER_TARGET,

    /** *Grant* names a pair the applied revision names already. */
    NAMED_BY_ARTICLE,

    /** *Do not grant* names a pair the applied revision does not name. */
    NOT_NAMED_BY_ARTICLE
  }
}
