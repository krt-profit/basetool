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

/**
 * One price cell. A side's price is the one the tool computes with: UEX's average, or the last
 * reported price without one (REQ-DATA-030). The backend chooses it; a side the terminal does not
 * trade has neither price.
 *
 * @typedef {object} MatrixCell
 * @property {number | null} [priceBuy] the purchase price per SCU
 * @property {number | null} [priceSell] the sale price per SCU
 * @property {number | null} [lastPriceBuy] the last reported purchase price per SCU
 * @property {number | null} [lastPriceSell] the last reported sale price per SCU
 */

/**
 * The texts of a cell's hint, `{0}` standing for the sale price or the only price and `{1}` for the
 * purchase price.
 *
 * @typedef {object} LastPriceTexts
 * @property {string} both a cell with both sides
 * @property {string} sell a cell with a sale only
 * @property {string} buy a cell with a purchase only
 */

/**
 * A price as a number when it is a positive amount.
 *
 * @param {unknown} value the raw price
 * @returns {number | null} the price, or `null` for absent, zero or negative
 */
export function positivePrice(value) {
    const n = typeof value === 'number' ? value : value == null ? NaN : Number(value);
    return isFinite(n) && n > 0 ? n : null;
}

/**
 * The highest sale price and the lowest purchase price of some cells.
 *
 * @param {(MatrixCell | undefined)[]} cells the cells of the shown terminals, absent ones included
 * @returns {{ bestSell: number | null, bestBuy: number | null }} the best price of each side
 */
export function bestPrices(cells) {
    /** @type {number[]} */
    const sales = [];
    /** @type {number[]} */
    const purchases = [];
    cells.forEach((cell) => {
        const sell = cell ? positivePrice(cell.priceSell) : null;
        const buy = cell ? positivePrice(cell.priceBuy) : null;
        if (sell !== null) sales.push(sell);
        if (buy !== null) purchases.push(buy);
    });
    return {
        bestSell: sales.length ? Math.max(...sales) : null,
        bestBuy: purchases.length ? Math.min(...purchases) : null,
    };
}

/**
 * The hint of a cell: what was last reported there.
 *
 * @param {MatrixCell | undefined} cell the cell
 * @param {LastPriceTexts} texts the texts by traded side
 * @param {(value: number) => string} format formats one price
 * @returns {string} the hint, or an empty string when the terminal trades neither side
 */
export function lastReportedText(cell, texts, format) {
    const sell = cell ? positivePrice(cell.lastPriceSell) : null;
    const buy = cell ? positivePrice(cell.lastPriceBuy) : null;
    if (sell !== null && buy !== null) {
        return texts.both.replace('{0}', format(sell)).replace('{1}', format(buy));
    }
    if (sell !== null) return texts.sell.replace('{0}', format(sell));
    return buy === null ? '' : texts.buy.replace('{0}', format(buy));
}
