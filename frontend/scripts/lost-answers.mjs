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

/** The ways a write of the route tool ends whose answer is lost, checked the same for every write (REQ-TRADE-111). */

import assert from 'node:assert/strict';
import test from 'node:test';

/** The moment the member writes. */
export const NOW = Date.parse('2026-05-10T08:00:00Z');

/**
 * Registers the tests of one write.
 *
 * @param {string} name what is written
 * @param {object} write the write
 * @param {(answers: object) => Promise<any>} write.open opens the page
 * @param {(page: any) => Promise<void>} write.send sends the write
 * @param {string} write.call its `METHOD address`
 * @param {string} write.read the call that tells whether it holds
 * @param {unknown} write.before what the read tells before the write
 * @param {unknown} write.after what it tells once the write holds
 * @param {unknown} [write.alike] what the read tells when everything the member sees looked like the
 *     sent state before the write, `after` when left out
 * @param {boolean} [write.isAlikeDone] whether that state is what the member asked for, whoever made it
 * @param {string | null} write.done the message after a write that holds, null for none
 * @param {string} [write.unknown] the message while nobody knows
 * @param {(page: any) => string | null} [write.line] reads the line that says so
 */
export function lostAnswers(
    name,
    {
        open,
        send,
        call,
        read,
        before,
        after,
        alike = after,
        isAlikeDone = true,
        done,
        unknown = 'lost',
        line = (page) => page.notice(),
    },
) {
    /** Opens the page and sends the write once per answer, after which the read tells `stored`. */
    const sent = async (t, steps, { first = before } = {}) => {
        t.mock.timers.enable({ apis: ['Date'], now: NOW });
        let today = { body: before };
        const left = [...steps];
        const page = await open({
            [read]: () => today,
            [call]: () => {
                const { answer, stored } = left.shift();
                today = stored;
                return answer;
            },
        });
        today = { body: first };
        for (const [index] of steps.entries()) {
            await send(page);
            assert.equal(page.asked(call).length, index + 1);
        }
        return page;
    };
    const LOST = { status: 504, body: { detail: 'try again' } };
    const STALE = { status: 409, body: { code: 'OPTIMISTIC_LOCK', detail: 'changed' } };
    const isDone = (page) => {
        assert.deepEqual(page.did.successes, done === null ? [] : [done]);
        assert.deepEqual([line(page), page.notice()], [null, null]);
        assert.deepEqual([page.did.errors, page.did.muted, page.did.reloads], [[], [], 0]);
    };
    const isUnknown = (page) => {
        assert.equal(line(page), `${unknown}<{0}|{1}>`);
        assert.deepEqual([page.did.successes, page.did.errors, page.did.muted], [[], [], []]);
    };

    test(`${name}, without an answer, is done once the read shows it`, async (t) => {
        isDone(await sent(t, [{ answer: LOST, stored: { body: after } }]));
    });

    test(`${name}, refused because the lost one arrived late, is done`, async (t) => {
        isDone(
            await sent(t, [
                { answer: LOST, stored: { body: before } },
                { answer: STALE, stored: { body: after } },
            ]),
        );
    });

    test(`${name}, refused on the first try, is no success whatever the read shows`, async (t) => {
        for (const stored of [before, after]) {
            const page = await sent(t, [{ answer: STALE, stored: { body: stored } }]);

            assert.deepEqual([page.did.successes, line(page)], [[], null]);
            t.mock.timers.reset();
        }
    });

    for (const [what, stored] of [
        ['does not show it', { body: before }],
        ['fails', { status: 502 }],
    ]) {
        test(`${name}, without an answer, stays unknown when the read ${what}`, async (t) => {
            isUnknown(await sent(t, [{ answer: LOST, stored }]));
        });
    }

    test(`${name}, without an answer, is ${isAlikeDone ? 'done' : 'unknown'} when it looked like that before`, async (t) => {
        const page = await sent(t, [{ answer: LOST, stored: { body: alike } }], { first: alike });
        if (isAlikeDone) isDone(page);
        else isUnknown(page);
    });
}
