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

/** Tells a write that was refused from one whose answer never came (REQ-TRADE-111). */

import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { routeText } from '/js/traderoute/route-text.js';

/** The first status of a server that failed, so that the write may have been stored. */
const FAILED = 500;

/** The status of a server that refuses a write before it stores anything. */
const UNAVAILABLE = 503;

/**
 * Lets a write say that its outcome is unknown when the answer is lost, instead of calling it failed.
 *
 * @template {KrtSendOpts} Options
 * @param {Options} options the options of the write
 * @param {object} [how] what else is known
 * @param {string} [how.text] what the member reads
 * @param {() => Promise<boolean>} [how.isStored] looks whether the write was stored after all and
 *     finishes it then
 * @returns {Options} the options to write with
 */
export function tellLost(options, { text = routeText('lost'), isStored } = {}) {
    const tell = async () => {
        if (!(await isStored?.())) showFrontendErrorToast(text);
        return true;
    };
    return {
        ...options,
        onNetworkError: tell,
        onError: (status, body, response) =>
            status >= FAILED && status !== UNAVAILABLE
                ? tell()
                : options.onError?.(status, body, response),
    };
}
