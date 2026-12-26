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
        done,
        unknown = 'lost',
        line = (page) => page.notice(),
    },
) {
    /** Sends the write, whose answer leaves the read with `stored`. */
    const sent = async (t, { answer, stored }) => {
        t.mock.timers.enable({ apis: ['Date'], now: NOW });
        let today = { body: before };
        const page = await open({
            [read]: () => today,
            [call]: () => {
                today = stored;
                return answer;
            },
        });
        await send(page);
        assert.equal(page.asked(call).length, 1);
        return page;
    };
    const LOST = { status: 504, body: { detail: 'try again' } };
    const OVERTAKEN = { status: 409, body: { code: 'OPTIMISTIC_LOCK', detail: 'changed' } };

    for (const [way, answer] of [
        ['without an answer', LOST],
        ['overtaken by an earlier one', OVERTAKEN],
    ]) {
        test(`${name}, ${way}, is done once the read shows it`, async (t) => {
            const page = await sent(t, { answer, stored: { body: after } });

            assert.deepEqual(page.did.successes, done === null ? [] : [done]);
            assert.deepEqual([line(page), page.notice()], [null, null]);
            assert.deepEqual([page.did.errors, page.did.muted, page.did.reloads], [[], [], 0]);
        });
    }

    for (const [what, stored] of [
        ['does not show it', { body: before }],
        ['fails', { status: 502 }],
    ]) {
        test(`${name}, without an answer, stays unknown when the read ${what}`, async (t) => {
            const page = await sent(t, { answer: LOST, stored });

            assert.equal(line(page), `${unknown}<{0}|{1}>`);
            assert.deepEqual([page.did.successes, page.did.errors, page.did.muted], [[], [], []]);
        });
    }

    test(`${name}, refused, is no success`, async (t) => {
        const page = await sent(t, { answer: OVERTAKEN, stored: { body: before } });

        assert.deepEqual([page.did.successes, line(page)], [[], null]);
    });
}
