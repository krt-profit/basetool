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

/** Keeps a choice on the page true to what the server answered. */

/**
 * Does what a choice asks for. When no answer comes, the choice goes back to the rendered one, unless
 * the member chose again or a new rendering replaced it.
 *
 * @param {HTMLSelectElement} select the choice
 * @param {() => Promise<boolean>} send asks for it; answers whether an answer came
 * @returns {Promise<boolean>} whether an answer came
 */
export async function choose(select, send) {
    const chosen = select.value;
    const answered = await send();
    if (!answered && select.isConnected && select.value === chosen) {
        const options = Array.from(select.options);
        select.value = (options.find((it) => it.defaultSelected) || options[0])?.value || '';
    }
    return answered;
}
