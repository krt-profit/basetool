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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads what the commodity terminals of a place trade (REQ-MAP-017). */
interface MapTradeRepository extends Repository<MaterialPrice, UUID> {

  /**
   * Reads some terminals.
   *
   * @param ids their ids; never empty
   * @return the terminals by name
   */
  @Query("SELECT t FROM Terminal t WHERE t.id IN :ids ORDER BY t.name, t.id")
  List<Terminal> findTerminals(@Param("ids") Collection<UUID> ids);

  /**
   * Reads the commodities some terminals buy or sell at a price.
   *
   * @param terminalIds the terminals; never empty
   * @return the prices by commodity name
   */
  @Query(
      """
      SELECT t.id AS terminalId, m.id AS materialId, m.name AS name, m.nameDe AS nameDe,
        p.priceBuy AS priceBuy, p.scuBuy AS scuBuy, p.priceSell AS priceSell,
        p.scuSell AS scuSell, p.dateModified AS reportedAt
      FROM MaterialPrice p JOIN p.terminal t JOIN p.material m
      WHERE t.id IN :terminalIds AND (p.priceBuy > 0 OR p.priceSell > 0)
        AND m.p4kDeletedAt IS NULL AND m.p4kHiddenAt IS NULL
      ORDER BY m.name, m.id
      """)
  List<OfferRow> findOffers(@Param("terminalIds") Collection<UUID> terminalIds);

  /** A commodity at a terminal. */
  interface OfferRow {

    /**
     * Returns the terminal.
     *
     * @return its id
     */
    UUID getTerminalId();

    /**
     * Returns the commodity.
     *
     * @return its id
     */
    UUID getMaterialId();

    /**
     * Returns the commodity's name.
     *
     * @return its English name
     */
    String getName();

    /**
     * Returns the commodity's German name.
     *
     * @return the game's name, or {@code null}
     */
    @Nullable
    String getNameDe();

    /**
     * Returns what a member pays.
     *
     * @return the price per SCU; {@code null} or zero when the terminal sells none
     */
    @Nullable
    BigDecimal getPriceBuy();

    /**
     * Returns what the terminal has to sell.
     *
     * @return the SCU, zero when it is out of it; {@code null} when none is reported
     */
    @Nullable
    Long getScuBuy();

    /**
     * Returns what a member gets.
     *
     * @return the price per SCU; {@code null} or zero when the terminal buys none
     */
    @Nullable
    BigDecimal getPriceSell();

    /**
     * Returns what the terminal buys.
     *
     * @return the SCU, zero when it takes none; {@code null} when none is reported
     */
    @Nullable
    Long getScuSell();

    /**
     * Returns when UEX's data was reported.
     *
     * @return the time, or {@code null}
     */
    @Nullable
    Instant getReportedAt();
  }
}
