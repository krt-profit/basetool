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

/** Stores a route from a dialog and says there what became of it (REQ-TRADE-111). */

import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { KnownRoutes, RouteNews, SentRoute, StoredLine } from '/js/traderoute/known-routes.js' */
/** @import { OwnDialog } from '/js/traderoute/own-dialog.js' */

/** The codes of a write that came from an older state. */
const STALE = ['OPTIMISTIC_LOCK', 'PESSIMISTIC_LOCK'];

/**
 * A route to store.
 *
 * @template {StoredLine} Line
 * @template Stored
 * @typedef {object} Storing
 * @property {SentRoute} sent the texts and the content
 * @property {string} url where the request goes
 * @property {Record<string, unknown>} payload what the request says
 * @property {string} [done] the key of the message after it is stored
 * @property {boolean} [staysOpen] whether the dialog goes on after it is stored
 * @property {string} [unknown] the key of the message while nobody knows whether it is stored
 * @property {string} failed the key of the message after a refusal
 * @property {HTMLButtonElement | null} submitter the pressed button
 * @property {(stored: Stored) => void} onStored hears of the answer
 * @property {(own: Line) => void} onFound hears of the stored route when its answer was lost
 */

/**
 * Stores a route and closes the dialog. When the answer is lost, the list tells whether the route is
 * there. The dialog stays with its texts when that is open, and names the routes that are new since
 * it opened; after such a request it looks again before it sends another one.
 *
 * @template {StoredLine} Line
 * @template Stored
 * @param {OwnDialog} dialog the dialog
 * @param {KnownRoutes<Line>} known the list as the dialog knows it
 * @param {Storing<Line, Stored>} storing the route
 */
export async function storeRoute(
    dialog,
    known,
    {
        sent,
        url,
        payload,
        done,
        staysOpen = false,
        unknown = 'store.unknown',
        failed,
        submitter,
        onStored,
        onFound,
    },
) {
    const { list } = known;
    const finish = () => {
        if (staysOpen) dialog.say('');
        else dialog.close();
    };
    const isFinished = (/** @type {RouteNews<Line> | null} */ news) => {
        if (!news?.own) return false;
        finish();
        if (done) showFrontendSuccessToast(routeText(done));
        onFound(news.own);
        return true;
    };
    const sayUnknown = () => dialog.say(routeText(unknown));
    const sayAdded = () => dialog.say(routeText('list.added', known.added.join(', ')));
    const lookAfterLost = async () => {
        const news = await known.look(sent);
        if (isFinished(news)) return;
        if (news && known.added.length > 0 && dialog.isShown()) sayAdded();
        else sayUnknown();
    };
    const tellRefused = async () => {
        if (!dialog.isShown() && !known.isUnanswered) {
            dialog.say(routeText('mission.changed.closed'));
            return;
        }
        const news = await known.look(sent);
        if (isFinished(news)) return;
        const isOpen = known.isUnanswered && (!news || known.added.length > 0);
        if (!dialog.isShown()) {
            if (isOpen) sayUnknown();
            else dialog.say(routeText('mission.changed.closed'));
        } else if (!news && known.isUnanswered) sayUnknown();
        else if (known.added.length > 0) sayAdded();
        else dialog.say(routeText('mission.changed'));
    };
    if (known.isUnanswered && !list.version) {
        const news = await known.look(sent);
        if (isFinished(news)) return;
        if (!news) {
            sayUnknown();
            return;
        }
        if (news.isFresh) {
            sayAdded();
            return;
        }
    }
    known.isSent = true;
    await routeFetch.write({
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
            return lookAfterLost();
        },
        onError: async (_status, body) => {
            if (!STALE.includes(body?.code)) return false;
            await tellRefused();
            return true;
        },
    });
}
