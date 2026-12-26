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

/** The requests of a flight, whose writes name the kind of device they come from (REQ-TRADE-158). */

import { krtFetch } from '/js/kernel/krt-fetch.js';

/** The header that names the kind of device. */
const DEVICE = 'X-Flight-Device';

/** Up to this width a device counts as a phone. */
const PHONE = '(max-width: 768px)';

/** @type {Pick<KrtFetchApi, 'write' | 'getJson'>} */
export const flightFetch = {
    getJson: krtFetch.getJson,
    write: (request) =>
        krtFetch.write({
            ...request,
            headers: { [DEVICE]: window.matchMedia(PHONE).matches ? 'PHONE' : 'DESKTOP' },
        }),
};
