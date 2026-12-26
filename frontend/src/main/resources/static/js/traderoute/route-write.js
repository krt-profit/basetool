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

/** Sends every write of the route tool and tells a refused one from one whose answer is lost (REQ-TRADE-111). */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { isLost } from '/js/traderoute/lost-answer.js';
import { sayOnPage } from '/js/traderoute/page-notice.js';
import { refusalOf } from '/js/traderoute/route-job.js';
import { withWait } from '/js/traderoute/route-status.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { OwnDialog } from '/js/traderoute/own-dialog.js' */
/** @import { JobRefusal } from '/js/traderoute/route-job.js' */

/** The codes of a refusal that an earlier request for the same change may have caused. */
const OVERTAKEN = ['OPTIMISTIC_LOCK', 'NOT_FOUND'];

/** The changes whose last answer is lost, each named by `changeOf`. */
const unanswered = new Set();

/**
 * What a write says besides the options of the transport.
 *
 * @typedef {object} LostAnswer
 * @property {Pick<OwnDialog, 'say'>} [dialog] the dialog that sends it, whose line says that nobody
 *     knows whether the write worked; without one the line of the page does
 * @property {string} [lostMessage] the text for that line
 */

/**
 * How a write finds out what became of it when its answer is lost.
 *
 * @typedef {object} OutcomeReader
 * @property {true} [stores] whether the request stores something
 * @property {() => Promise<unknown>} reread reads whether what was sent holds by now: what the answer
 *     would have told, or null; a write that holds ends like an answered one
 * @property {undefined} [onLost] left to the other way
 */

/**
 * A write that finds out itself what became of it.
 *
 * @typedef {object} OutcomeTeller
 * @property {true} [stores] whether the request stores something
 * @property {() => unknown} onLost finds out what became of the write and says so
 * @property {undefined} [reread] left to the other way
 */

/**
 * A request that stores nothing, whose caller hears of every answer itself.
 *
 * @typedef {object} NothingStored
 * @property {false} stores whether the request stores something
 * @property {undefined} [onLost] not needed
 * @property {undefined} [reread] not needed
 */

/** @typedef {KrtWriteOpts & LostAnswer & (OutcomeReader | OutcomeTeller | NothingStored)} RouteWriteOpts */

/**
 * The requests of the route tool.
 *
 * @typedef {object} RouteFetch
 * @property {(options: RouteWriteOpts) => Promise<KrtWriteResult>} write sends a write
 * @property {KrtFetchApi['getJson']} getJson reads
 */

/**
 * Names what a request changes. A PUT or DELETE names it in its address, whose query only carries a
 * version; a POST names it in its body.
 *
 * @param {KrtWriteOpts} options the request
 * @returns {string} the name
 */
function changeOf({ method, url, payload }) {
    const [address] = String(url).split('?');
    return `${method} ${address} ${method === 'POST' ? JSON.stringify(payload) : ''}`;
}

/**
 * Says why the server refused a request and when it takes the next one.
 *
 * @param {JobRefusal} refusal the refusal
 * @param {string | undefined} failed the text for one without a reason
 * @returns {boolean} false when the server names no time, which leaves it to the transport to say why
 */
function tellWait({ message, retryAfter }, failed) {
    if (retryAfter === null) return false;
    showFrontendErrorToast(withWait(message ?? failed ?? routeText('status.failed'), retryAfter));
    return true;
}

/** @type {RouteFetch['write']} */
async function write({ stores = true, dialog, lostMessage, reread, onLost, ...options }) {
    if (!stores) return krtFetch.write(options);
    const say = dialog?.say ?? sayOnPage;
    const change = changeOf(options);
    /** @type {unknown} */
    let found = null;
    const holds = async () => {
        found = (await reread?.().catch(() => null)) ?? null;
        if (found === null) return false;
        say('');
        if (options.successMessage) showFrontendSuccessToast(options.successMessage);
        await options.onSuccess?.(found);
        return true;
    };
    const tell = async () => {
        unanswered.add(change);
        if (onLost) await onLost();
        else {
            say(lostMessage ?? routeText('lost'));
            await holds();
        }
        return true;
    };
    if (!onLost) say('');
    const answer = await krtFetch.write({
        ...options,
        onNetworkError: tell,
        onError: async (status, body, response) => {
            if (isLost(status)) return tell();
            const isOvertaken = unanswered.has(change) && OVERTAKEN.includes(body?.code);
            if (isOvertaken && (await holds())) return true;
            const isHandled = await options.onError?.(status, body, response);
            return isHandled || tellWait(refusalOf(status, body, response), options.errorMessage);
        },
    });
    const result = found === null ? answer : { ...answer, ok: true, body: found };
    if (result.ok) unanswered.delete(change);
    return result;
}

/** @type {RouteFetch} */
export const routeFetch = { write, getJson: (url, options) => krtFetch.getJson(url, options) };
