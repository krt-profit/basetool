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

/** Stores a route from a dialog and says there that it runs and what became of it (REQ-TRADE-111). */

import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { workingStatus } from '/js/traderoute/route-status.js';
import { routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { KnownRoutes, RouteNews, SentRoute, StoredLine } from '/js/traderoute/known-routes.js' */
/** @import { LiveRoute } from '/js/traderoute/live-route.js' */
/** @import { OwnDialog } from '/js/traderoute/own-dialog.js' */

/** The code of a write that came from an older state. */
const STALE = 'OPTIMISTIC_LOCK';

/** The codes of a write whose flight changed meanwhile. */
const FLOWN_ON = ['TRADE_ROUTE_FLIGHT_CHANGED', STALE];

/**
 * The keys of what the dialog says.
 *
 * @typedef {object} StoringTexts
 * @property {string} [running] while the request runs
 * @property {string} [done] after the route is stored
 * @property {string} [unknown] while nobody knows whether it is stored
 * @property {string} failed after a refusal
 */

/**
 * A route to store.
 *
 * @template {StoredLine} Line
 * @template Stored
 * @typedef {object} Storing
 * @property {SentRoute} sent the texts and the content
 * @property {string} url where the request goes
 * @property {Record<string, unknown>} payload what the request says
 * @property {StoringTexts} texts what the dialog says
 * @property {LiveRoute['renew']} [renew] reads the route of a flight again, left out for one that
 *     never changes
 * @property {boolean} [staysOpen] whether the dialog goes on after it is stored
 * @property {HTMLButtonElement | null} submitter the pressed button
 * @property {(stored: Stored) => void} onStored hears of the answer
 * @property {(own: Line) => void} onFound hears of the stored route when its answer was lost
 * @property {(code: string | undefined) => boolean} [onRefused] hears why the route is not stored; true
 *     when the dialog says so itself
 */

/**
 * Finds the words for a route that does not show as stored.
 *
 * @template {StoredLine} Line
 * @param {KnownRoutes<Line>} known the list after a look
 * @param {object} state what the look came to
 * @param {boolean} state.isRead whether the list could be read
 * @param {boolean} state.isRefused whether the last request was refused
 * @param {boolean} state.isShown whether the dialog still shows
 * @param {string} state.unknown the key of the message while nobody knows
 * @returns {string} the message
 */
function wordsAfter({ added, isUnanswered }, { isRead, isRefused, isShown, unknown }) {
    const isNamed = added.length > 0 && (isRead || !isUnanswered);
    if (isShown && isNamed) return routeText('list.added', added.join(', '));
    if (isUnanswered && (!isRefused || !isRead || isNamed)) return routeText(unknown);
    return routeText(isShown ? 'mission.changed' : 'mission.changed.closed');
}

/**
 * Stores a route, shows meanwhile that it runs and closes the dialog. When the answer is lost, the list
 * tells whether the route is there. The dialog stays with its texts when that is open, and names the
 * routes that are new since it opened; after such a request it looks again before it sends another one.
 *
 * @template {StoredLine} Line
 * @template Stored
 * @param {OwnDialog} dialog the dialog
 * @param {KnownRoutes<Line>} known the list as the dialog knows it
 * @param {Storing<Line, Stored>} storing the route
 */
export async function storeRoute(dialog, known, storing) {
    const { sent, url, payload, texts, submitter, renew, onStored, onFound } = storing;
    const { running = 'store.running', done, unknown = 'store.unknown', failed } = texts;
    const finish = () => {
        if (storing.staysOpen) dialog.say('');
        else dialog.close();
    };
    /** Looks at the list, ends the dialog for the member's own route and else says what is known. */
    const look = async (/** @type {boolean} */ isRefused) => {
        const isAsked = dialog.isShown() || known.isUnanswered;
        const news = isAsked ? await known.look(sent) : null;
        if (news?.own) {
            finish();
            if (done) showFrontendSuccessToast(routeText(done));
            onFound(news.own);
        } else {
            const isShown = dialog.isShown();
            dialog.say(wordsAfter(known, { isRead: news !== null, isRefused, isShown, unknown }));
        }
        return news;
    };
    if (known.isUnanswered && !known.list.version) {
        const news = await look(false);
        if (!news || news.own || news.isFresh) return;
    }
    known.isSent = true;
    await dialog.work(workingStatus(running).markup, () =>
        routeFetch.write({
            method: 'POST',
            url,
            payload,
            successMessage: done && routeText(done),
            errorMessage: routeText(failed),
            submitter: submitter ?? undefined,
            onSuccess: (/** @type {Stored} */ stored) => {
                finish();
                onStored(stored);
            },
            onLost: () => {
                known.isUnanswered = true;
                return look(false);
            },
            onError: async (_status, body) => {
                if (storing.onRefused?.(body?.code)) return true;
                if (renew && FLOWN_ON.includes(body?.code)) {
                    const reason = await renew();
                    if (known.isUnanswered) await look(false);
                    else dialog.say(reason);
                    return true;
                }
                if (body?.code !== STALE) return false;
                await look(true);
                return true;
            },
        }),
    );
}
