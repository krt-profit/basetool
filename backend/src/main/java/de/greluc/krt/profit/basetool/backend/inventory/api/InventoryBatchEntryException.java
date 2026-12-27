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

package de.greluc.krt.profit.basetool.backend.inventory.api;

import de.greluc.krt.profit.basetool.backend.kernel.AppException;
import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import de.greluc.krt.profit.basetool.backend.kernel.ErrorDisclosurePolicy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.http.HttpStatus;

/**
 * The refusal of one entry of a booking with several entries (REQ-INV-073): the problem response is
 * the refused entry's own, plus the extension property {@code entry} with its 1-based position.
 */
public final class InventoryBatchEntryException extends DomainProblem {

  /** The name of the problem's extension property that carries {@link #entry}. */
  public static final String ENTRY_PROPERTY = "entry";

  /** The 1-based position of the refused entry within the booking. */
  @Getter private final int entry;

  /** The refusal the entry met, which decides status, code, texts and every other property. */
  private final AppException refusal;

  /**
   * Wraps the refusal of one entry; a refusal without a message keeps its detail key, which the
   * problem handler resolves to the same text.
   *
   * @param entry the 1-based position of the refused entry
   * @param refusal the refusal the entry met
   */
  public InventoryBatchEntryException(int entry, @NotNull AppException refusal) {
    super(Objects.requireNonNullElse(refusal.getMessage(), refusal.detailKey()), refusal);
    this.entry = entry;
    this.refusal = refusal;
  }

  /**
   * The status of the entry's refusal.
   *
   * @return the refusal's status
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return refusal.status();
  }

  /**
   * The code of the entry's refusal.
   *
   * @return the refusal's code
   */
  @NotNull
  @Override
  public String code() {
    return refusal.code();
  }

  /**
   * The log label of the entry's refusal.
   *
   * @return the refusal's log label
   */
  @NotNull
  @Override
  public String logLabel() {
    return refusal.logLabel();
  }

  /**
   * The problem-type suffix of the entry's refusal.
   *
   * @return the refusal's type suffix
   */
  @NotNull
  @Override
  public String typeSuffix() {
    return refusal.typeSuffix();
  }

  /**
   * The title bundle key of the entry's refusal.
   *
   * @return the refusal's title key
   */
  @NotNull
  @Override
  public String titleKey() {
    return refusal.titleKey();
  }

  /**
   * The detail bundle key of the entry's refusal.
   *
   * @return the refusal's detail key
   */
  @NotNull
  @Override
  public String detailKey() {
    return refusal.detailKey();
  }

  /**
   * The disclosure policy of the entry's refusal.
   *
   * @return the refusal's disclosure policy
   */
  @NotNull
  @Override
  public ErrorDisclosurePolicy disclosurePolicy() {
    return refusal.disclosurePolicy();
  }

  /**
   * The extension properties of the entry's refusal, plus {@code entry}.
   *
   * @return the refusal's properties and the entry's position
   */
  @NotNull
  @Unmodifiable
  @Override
  public Map<String, Object> extraProperties() {
    Map<String, Object> properties = new LinkedHashMap<>(refusal.extraProperties());
    properties.put(ENTRY_PROPERTY, entry);
    return Map.copyOf(properties);
  }

  /**
   * The arguments of the entry's refusal's text.
   *
   * @return the refusal's message arguments
   */
  @NotNull
  @Unmodifiable
  @Override
  public List<String> messageArguments() {
    return refusal.messageArguments();
  }

  /**
   * The response headers of the entry's refusal.
   *
   * @return the refusal's headers
   */
  @NotNull
  @Unmodifiable
  @Override
  public Map<String, String> responseHeaders() {
    return refusal.responseHeaders();
  }

  /**
   * Whether the entry's refusal is a routine answer.
   *
   * @return the refusal's answer
   */
  @Override
  public boolean routineAnswer() {
    return refusal.routineAnswer();
  }

  /**
   * The log fields of the entry's refusal, plus {@code entry}.
   *
   * @return the refusal's log fields and the entry's position
   */
  @NotNull
  @Override
  public Map<String, ?> logExtra() {
    Map<String, Object> fields = new LinkedHashMap<>();
    Map<String, ?> own = refusal.logExtra();
    if (own != null) {
      fields.putAll(own);
    }
    fields.put(ENTRY_PROPERTY, entry);
    return fields;
  }
}
