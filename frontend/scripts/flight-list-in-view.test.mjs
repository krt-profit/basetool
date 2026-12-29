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

/**
 * The list of a flight on the starmap that is out of sight for a while, behind the details of a place, a
 * measurement, a search or a lowered sheet: it comes back as the member left it, unless the flight moved.
 */

import assert from 'node:assert/strict';
import test from 'node:test';
import { later } from './flight-harness.mjs';
import { BODY, flying, openFlight, ROOM, ROUTE, ticked } from './map-flight-harness.mjs';

const ROOM_IN_VIEW = 260;
const ROW = 50;

/** Opens a flight whose list scrolls like the one of a browser, and tells where it was moved. */
async function openList() {
    const page = await openFlight(ticked(flying()));
    const section = page.element(ROUTE);
    const row = { offsetHeight: ROW };
    const room = {};
    const list = { moves: 0, entry: 300 };
    section.style = {
        setProperty: (name, value) => (room[name] = value),
        removeProperty: (name) => delete room[name],
    };
    section.getBoundingClientRect = () => ({ top: 100 });
    section.scrollTop = 0;
    page.element(BODY).parts = {
        '[data-map-flight-buttons]': row,
        '.is-current': {
            getBoundingClientRect: () => ({ top: 100 + list.entry - 50, bottom: 100 + list.entry }),
            scrollIntoView: () => (list.moves += 1),
        },
    };
    const draw = () => page.click('starmap-crumbs', { mapLevel: '' });
    const size = async (height) => {
        section.clientHeight = height;
        row.offsetHeight = height && ROW;
        await page.resize(300, 300);
    };
    await size(ROOM_IN_VIEW);
    await draw();
    list.moves = 0;
    section.scrollTop = 0;
    return {
        page,
        list,
        room,
        draw,
        size,
        scrolled: () => section.scrollTop,
        /** Draws the page with a higher row of buttons, and lets the browser tell the size. */
        grow: async (more) => {
            row.offsetHeight = ROW + more;
            await draw();
            page.element(BODY).clientHeight += more;
            await page.resize(300, 300);
        },
        hide: () => size(0),
        /** Shows the list by drawing the page, before the browser tells the size. */
        showDrawn: async () => {
            section.clientHeight = ROOM_IN_VIEW;
            row.offsetHeight = ROW;
            await draw();
            await size(ROOM_IN_VIEW);
        },
    };
}

test('a list the member scrolled stays there behind the details of a place', async () => {
    const { list, room, hide, draw, showDrawn } = await openList();
    await hide();
    await draw();
    assert.equal(room[ROOM], `${ROW}px`, 'a row out of sight has no height to go by');
    await showDrawn();
    assert.equal(list.moves, 0);
});

test('a step taken while the list is out of sight is shown with it', async () => {
    for (const shown of ['drawn', 'raised']) {
        const { page, list, hide, size, showDrawn } = await openList();
        await hide();
        page.backend.state = later(page.backend.state, { step: 1 });
        await page.signal();
        assert.match(page.list(), /flight\.arrived/);
        assert.equal(list.moves, 0, 'nothing moves out of sight');
        await (shown === 'drawn' ? showDrawn() : size(ROOM_IN_VIEW));
        assert.equal(list.moves, 1, shown);
        await showDrawn();
        assert.equal(list.moves, 1, `${shown}: once`);
    }
});

test('the entry stays in view when the list comes back with less room', async () => {
    const { list, hide, size } = await openList();
    list.entry = 200;
    await hide();
    assert.equal(list.moves, 0, 'nothing moves out of sight');
    await size(ROOM_IN_VIEW - 30);
    assert.equal(list.moves, 1);
    list.entry = 300;
    await hide();
    await size(ROOM_IN_VIEW - 60);
    assert.equal(list.moves, 1, 'one the member scrolled away stays there');
});

test('a notice keeps an entry in view and leaves one the member scrolled away', async () => {
    const { list, grow } = await openList();
    list.entry = 300;
    await grow(40);
    assert.equal(list.moves, 0);
    await grow(0);
    list.entry = 200;
    await grow(40);
    assert.equal(list.moves, 1);
});

test('the entry stays clear of the row where the browser scrolls it only to the end', async () => {
    const { list, scrolled, grow } = await openList();
    list.entry = 200;
    await grow(0);
    assert.equal(scrolled(), 0);
    await grow(40);
    assert.equal(list.moves, 1);
    assert.equal(scrolled(), 30, 'as far as the row covers the entry');
});

test('a flight that is opened again shows its step', async () => {
    const { page, list } = await openList();
    await page.click(BODY, { mapRouteClose: '' });
    assert.equal(list.moves, 0);
    await page.back();
    assert.match(page.list(), /data-map-flight="on"/);
    assert.equal(list.moves, 1);
});
