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

/** The texts the starmap page hands to its scripts, read from the template (REQ-MAP-013). */

import { readFileSync } from 'node:fs';

const TEMPLATE = new URL('../src/main/resources/templates/starmap/starmap.html', import.meta.url);

/** The names of the page's texts. */
export const TEXT_KEYS = new Set(
    [...readFileSync(TEMPLATE, 'utf8').matchAll(/^\s*'([^']+)': \/\*\[\[#\{/gm)].map(
        ([, key]) => key,
    ),
);

/** The page's texts for a test: each reads as its own name with a placeholder; no others exist. */
export const TEXTS = new Proxy(
    {},
    {
        get: (_target, key) => {
            if (!TEXT_KEYS.has(key)) throw new Error(`The page has no text ${String(key)}`);
            return `${String(key)}{0}`;
        },
    },
);
