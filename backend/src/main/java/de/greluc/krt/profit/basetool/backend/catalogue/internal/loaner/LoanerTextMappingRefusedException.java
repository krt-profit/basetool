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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueProblemCode;
import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import java.io.Serial;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * Thrown when a write would map a text of the loaner matrix against its rules (REQ-HANGAR-027,
 * REQ-HANGAR-028). Answers {@code 400} with code {@code CATALOGUE_LOANER_TEXT_MAPPING_REFUSED}.
 */
@Getter
public final class LoanerTextMappingRefusedException extends DomainProblem {

  @Serial private static final long serialVersionUID = 1L;

  /** Which rule the write broke. */
  private final Reason reason;

  /**
   * Creates the refusal; the message is the i18n key of the localized detail.
   *
   * @param reason which rule the write broke
   */
  public LoanerTextMappingRefusedException(@NotNull Reason reason) {
    super("problem.catalogue_loaner_text_mapping_refused.detail");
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
    return CatalogueProblemCode.CATALOGUE_LOANER_TEXT_MAPPING_REFUSED.status();
  }

  /**
   * The stable code of the refusal.
   *
   * @return {@code CATALOGUE_LOANER_TEXT_MAPPING_REFUSED}
   */
  @NotNull
  @Override
  public String code() {
    return CatalogueProblemCode.CATALOGUE_LOANER_TEXT_MAPPING_REFUSED.code();
  }

  /**
   * The label the handler's log line names the refusal by.
   *
   * @return {@code "Loaner text mapping refused"}
   */
  @NotNull
  @Override
  public String logLabel() {
    return "Loaner text mapping refused";
  }

  /** The rules of a text's mapping. */
  public enum Reason {

    /** A named ship type does not exist. */
    UNKNOWN_SHIP_TYPE,

    /** A loaner text would map to a type that is no flight-ready game type. */
    NOT_A_LOANER_TARGET,

    /** A confirmation by selection held a text that is not open. */
    NOT_OPEN,

    /** A confirmation by selection held a grouped text or one without a proposal. */
    CONFIRM_ALONE
  }
}
