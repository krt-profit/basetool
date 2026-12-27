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

import { placeBubbleAt } from '/js/kernel/krt-hint-bubble.js';

/**
 * A price cell by its line in the grid and its terminal column.
 *
 * @typedef {object} CellPosition
 * @property {number} line the index of its render line
 * @property {number} col the index of its terminal
 */

/**
 * The grid the keys move in. Its lines are rendered only around the visible part.
 *
 * @typedef {object} CellGrid
 * @property {() => number} lines the number of render lines
 * @property {() => number} cols the number of terminals
 * @property {() => number} page the number of lines one page key moves
 * @property {(line: number) => boolean} isRow whether a line is a material row, not a category head
 * @property {(line: number) => void} reveal renders a line that lies outside the rendered part
 */

/** The price cells the keys reach. */
const CELL = 'td[data-col]';

/**
 * The nearest material row from a line on, in one direction.
 *
 * @param {CellGrid} grid the grid
 * @param {number} from the first line looked at
 * @param {1 | -1} step the direction
 * @returns {number | null} the row's line, or `null` when there is none that way
 */
function rowFrom(grid, from, step) {
    for (let line = from; line >= 0 && line < grid.lines(); line += step) {
        if (grid.isRow(line)) return line;
    }
    return null;
}

/**
 * The cell a key leads to: the arrow keys go to the neighbour and pass over category heads, Home
 * and End go to the first and the last terminal, the page keys one page up or down.
 *
 * @param {string} key the `KeyboardEvent.key`
 * @param {CellPosition} at the current cell
 * @param {CellGrid} grid the grid
 * @returns {CellPosition | null} the cell, the current one at the edge, or `null` for another key
 */
export function cellAfterKey(key, at, grid) {
    const lastCol = grid.cols() - 1;
    const lastLine = grid.lines() - 1;
    const col = at.col;
    switch (key) {
        case 'ArrowLeft':
            return { line: at.line, col: Math.max(0, col - 1) };
        case 'ArrowRight':
            return { line: at.line, col: Math.min(lastCol, col + 1) };
        case 'Home':
            return { line: at.line, col: 0 };
        case 'End':
            return { line: at.line, col: lastCol };
        case 'ArrowUp':
            return { line: rowFrom(grid, at.line - 1, -1) ?? at.line, col };
        case 'ArrowDown':
            return { line: rowFrom(grid, at.line + 1, 1) ?? at.line, col };
        case 'PageUp': {
            const target = Math.max(0, at.line - grid.page());
            return { line: rowFrom(grid, target, 1) ?? at.line, col };
        }
        case 'PageDown': {
            const target = Math.min(lastLine, at.line + grid.page());
            return { line: rowFrom(grid, target, -1) ?? at.line, col };
        }
        default:
            return null;
    }
}

/**
 * Makes the price cells of the matrix reachable by keyboard and shows a cell's hint in one shared
 * bubble while the cell is hovered or focused. The grid is one tab stop; the keys of
 * {@link cellAfterKey} move inside it and Escape closes the bubble. The bubble repeats the hidden
 * `.mtx-last` text of the cell, which a screen reader reads with the prices.
 *
 * @param {HTMLElement} body the table body the lines are rendered into
 * @param {HTMLElement} bubble the shared `.scu-hint__bubble`
 * @param {CellGrid} grid the grid
 * @returns {{ renderWith: (draw: () => void) => void }} draws the lines and keeps the tab stop, and
 *     the focus when it lay in the replaced cell
 */
export function initMatrixCellHints(body, bubble, grid) {
    /** @type {CellPosition | null} */
    let tabStop = null;
    /** @type {Element | null} */
    let anchor = null;
    let pointerX = 0;
    let pointerY = 0;

    /**
     * The rendered cell at a position.
     *
     * @param {CellPosition | null} at the position
     * @returns {HTMLElement | null} the cell, or `null` when its line is not rendered
     */
    function cellAt(at) {
        return at === null
            ? null
            : body.querySelector(`tr[data-line="${at.line}"] td[data-col="${at.col}"]`);
    }

    /**
     * The price cell an event came from.
     *
     * @param {EventTarget | null} target the event target
     * @returns {HTMLElement | null} the cell
     */
    function cellOf(target) {
        return target instanceof Element ? target.closest(CELL) : null;
    }

    /** @param {Element | null} cell the cell to explain, or `null` to close the bubble */
    function explain(cell) {
        const text = cell ? cell.querySelector('.mtx-last')?.textContent || '' : '';
        anchor = text ? cell : null;
        bubble.classList.toggle('is-open', anchor !== null);
        if (anchor) {
            bubble.textContent = text;
            placeBubbleAt(anchor, bubble);
        }
    }

    /**
     * Makes one cell the tab stop of the grid.
     *
     * @param {HTMLElement} cell the cell
     */
    function holdTabStop(cell) {
        cellAt(tabStop)?.setAttribute('tabindex', '-1');
        const row = cell.closest('tr');
        tabStop = {
            line: Number(row?.getAttribute('data-line')),
            col: Number(cell.getAttribute('data-col')),
        };
        cell.setAttribute('tabindex', '0');
    }

    /** @returns {HTMLElement | null} the focused price cell */
    function focusedCell() {
        const cell = cellOf(document.activeElement);
        return cell && body.contains(cell) ? cell : null;
    }

    /** @param {() => void} draw replaces the rendered lines */
    function renderWith(draw) {
        const hadFocus = focusedCell() !== null;
        explain(null);
        draw();
        const kept = cellAt(tabStop);
        const cell = kept || /** @type {HTMLElement | null} */ (body.querySelector(CELL));
        if (cell) holdTabStop(cell);
        if (kept && hadFocus) kept.focus({ preventScroll: true });
    }

    // Scrolling moves cells under a resting pointer; the hint then stays with the focused cell.
    body.addEventListener('mouseover', (event) => {
        const moved = event.clientX !== pointerX || event.clientY !== pointerY;
        pointerX = event.clientX;
        pointerY = event.clientY;
        if (moved || !focusedCell()) explain(cellOf(event.target) || focusedCell());
    });
    body.addEventListener('mouseleave', () => explain(focusedCell()));
    body.addEventListener('focusin', (event) => {
        const cell = cellOf(event.target);
        if (cell) holdTabStop(cell);
        explain(cell);
    });
    body.addEventListener('focusout', () => explain(null));
    body.addEventListener('keydown', (event) => {
        const cell = cellOf(event.target);
        if (!cell || !tabStop || event.ctrlKey || event.altKey || event.metaKey) return;
        if (event.key === 'Escape') {
            explain(null);
            return;
        }
        const next = cellAfterKey(event.key, tabStop, grid);
        if (!next) return;
        event.preventDefault();
        if (!cellAt(next)) grid.reveal(next.line);
        cellAt(next)?.focus();
    });
    window.addEventListener('scroll', () => anchor && placeBubbleAt(anchor, bubble), {
        capture: true,
        passive: true,
    });
    return { renderWith };
}
