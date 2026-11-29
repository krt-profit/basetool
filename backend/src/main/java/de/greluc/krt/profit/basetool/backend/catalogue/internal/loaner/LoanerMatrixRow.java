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

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;

/** One table row of a kept revision, stored as the article writes it (REQ-HANGAR-023). */
@Entity
@Table(name = "loaner_matrix_row")
@Getter
@Setter
@NoArgsConstructor
public class LoanerMatrixRow {

  /** Stable identity, generated on persist. */
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The revision the row belongs to. */
  @Column(name = "revision_id", nullable = false)
  private UUID revisionId;

  /** The row's place in the table, from 0. */
  @Column(nullable = false)
  private int position;

  /** The ship cell's text. */
  @Column(name = "ship_text", nullable = false, length = 200)
  private String shipText;

  /** Whether a cell of the row sets a text colour of its own (the article's red mark). */
  @Column(nullable = false)
  private boolean marked;

  /** The loaner cell's items in their order. */
  @ElementCollection
  @CollectionTable(name = "loaner_matrix_row_loaner", joinColumns = @JoinColumn(name = "row_id"))
  @OrderColumn(name = "position")
  @Column(name = "loaner_text", nullable = false, length = 200)
  private @NotNull List<String> loanerTexts = new ArrayList<>();

  /**
   * Reads the row back into the parser's form.
   *
   * @return the row as plain texts with its mark
   */
  public @NotNull LoanerMatrixRowText text() {
    return new LoanerMatrixRowText(shipText, loanerTexts, marked);
  }
}
