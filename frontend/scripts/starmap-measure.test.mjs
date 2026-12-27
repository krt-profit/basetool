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
 * Tests of measuring on the starmap (REQ-MAP-001, REQ-MAP-002, REQ-MAP-006…008): the chain of points,
 * when its values are asked for, what a missing point or a refusal leaves, the line on the map, and
 * the way through it all by keyboard.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';
import { AREA, open, openIn, OVERVIEW, SYSTEM } from './starmap-page-harness.mjs';

const source = flattenModule([
    'starmap/starmap-measurement.js',
    'starmap/starmap-measure-layer.js',
]);
globalThis.window = {
    krtMapI18n: new Proxy({}, { get: (_target, key) => `${String(key)}{0}` }),
    krtI18nText: (value) => value,
};
globalThis.document ??= { documentElement: { lang: 'de' } };
const { Measurement, measureLayer, flightText, wayText } = vm.runInThisContext(
    `(() => { ${source}\nreturn { Measurement, measureLayer, flightText, wayText }; })()`,
);

/** Waits until every promise that is due has run. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

/** A known section of a length. */
const known = (metres, extra = {}) => ({ status: 'KNOWN', metres, estimates: [], ...extra });

/** Answers a request with one section of 1,000 km per pair of points. */
const answered = (points) => ({
    status: 200,
    measured: { sections: points.slice(1).map(() => known(1e6)) },
    reason: null,
    retryAfter: 0,
});

/** A refusal of a request. */
const refusal = (status, extra = {}) => ({
    status,
    measured: null,
    reason: null,
    retryAfter: 0,
    ...extra,
});

/** A measurement over the objects a to l of one loaded system, and what it did. */
function chainOf({ ask = answered, state = 'ready', most = 10 } = {}) {
    const objects = new Map(
        [...'abcdefghijkl'].map((id) => [id, { id, name: `Place ${id}`, systemId: 'stanton' }]),
    );
    const did = { asked: [], stored: [], waits: [], reread: [], measured: 0 };
    const world = { state, onReread: () => {} };
    const measurement = new Measurement({
        ask: async (points) => {
            did.asked.push(points.join(''));
            return ask(points, did.asked.length);
        },
        reread: async (systems) => {
            did.reread.push(systems);
            world.onReread();
            return true;
        },
        stateOf: () => world.state,
        find: (id) => objects.get(id),
        most: () => most,
        store: (points) => did.stored.push(points),
        later: (run, seconds) => {
            const wait = { run, seconds, stopped: false };
            did.waits.push(wait);
            return () => (wait.stopped = true);
        },
        onChange: () => {},
        onMeasured: () => (did.measured += 1),
    });
    return { measurement, objects, did, world };
}

/** Starts a measurement and appends points. */
async function measured(ids, options) {
    const chain = chainOf(options);
    chain.measurement.start();
    for (const id of ids) {
        chain.measurement.add(id);
        await settle();
    }
    return chain;
}

{
    const { measurement, did } = await measured('ab');
    assert.deepEqual(did.asked, ['ab'], 'one point alone is not asked for');
    measurement.add('c');
    assert.deepEqual(
        measurement.view().sections.map(({ state }) => state),
        ['known', 'asked'],
        'a value stays while another one is due',
    );
    assert.equal(measurement.view().total.state, 'asked');
    await settle();
    const { points, sections, total } = measurement.view();
    assert.equal(points.map(({ letter }) => letter).join(''), 'ABC');
    assert.equal(sections.length, 2);
    assert.deepEqual({ ...total }, { state: 'known', metres: 2e6, seconds: null });
    assert.equal(did.measured, 2);

    measurement.takeBack();
    await settle();
    assert.equal(did.asked.length, 2, 'a value that is there is not asked for again');
    assert.equal(measurement.view().total.metres, 1e6);
}

{
    const { measurement } = await measured('abcdefghij');
    assert.equal(measurement.add('k'), 'full', 'an eleventh point is refused by the page');
    assert.equal(measurement.view().points.length, 10);
    assert.equal(measurement.view().points.at(-1).letter, 'J');
}

{
    const { measurement, did } = await measured('abc', { most: 3 });
    assert.equal(measurement.add('d'), 'full', 'the server sets how many points there may be');
    assert.equal(measurement.view().points.length, 3);
    assert.equal(did.asked.length, 2, 'the refused point is not asked for');
}

{
    const { measurement, did } = chainOf({ most: 3, state: 'loading' });
    const stored = [...'abcde'].map((id) => ({ id, name: id, systemId: 'stanton' }));
    measurement.start(stored);
    assert.equal(measurement.shorten(), true, 'a stored chain is cut down to the limit');
    assert.equal(did.stored.at(-1).length, 3, 'and remembered as it is by now');
    assert.equal(measurement.shorten(), false, 'one that fits stays');
    measurement.compare();
    await settle();
    assert.deepEqual(did.asked, ['abc'], 'the points beyond the limit are never sent');
}

{
    const { measurement, objects } = await measured('a');
    assert.equal(measurement.add('a'), 'same');
    objects.get('b').mark = 'NOT_IN_GAME';
    assert.equal(measurement.add('b'), 'unfit');
    assert.equal(measurement.add('unknown'), 'unfit');
    assert.equal(measurement.view().points.length, 1);
}

{
    let gone = false;
    const { measurement, objects, did, world } = await measured('abcd', {
        ask: (points) => (points.includes('b') && gone ? refusal(400) : answered(points)),
    });
    gone = true;
    world.onReread = () => {
        objects.delete('b');
        measurement.compare();
    };
    measurement.add('e');
    await settle();
    await settle();
    const { points, sections, total } = measurement.view();
    assert.deepEqual(
        points.map(({ state }) => state),
        ['there', 'missing', 'there', 'there', 'there'],
    );
    assert.equal(points[1].name, 'Place b', 'a missing point keeps its last name');
    assert.equal(points[1].letter, 'B');
    assert.deepEqual(
        sections.map(({ state }) => state),
        ['broken', 'broken', 'known', 'known'],
    );
    assert.equal(total.state, 'broken');
    assert.equal(total.metres, null);
    assert.equal(did.asked.at(-1), 'cde', 'no request carries the missing point');

    measurement.remove(1);
    await settle();
    assert.equal(did.asked.at(-1), 'acde', 'the neighbours are joined and measured');
    assert.equal(measurement.view().total.state, 'known');
}

{
    const { measurement, objects } = await measured('aba');
    objects.delete('b');
    measurement.compare();
    measurement.remove(1);
    assert.deepEqual(
        measurement.view().points.map(({ id }) => id),
        ['a'],
        'two equal neighbours become one point',
    );
}

{
    const { measurement, did } = await measured('ab', {
        ask: () => refusal(400, { reason: 'too far' }),
    });
    await settle();
    const { state, reason, sections, points } = measurement.view();
    assert.equal(state, 'failed', 'a refusal while no point is missing is a failure');
    assert.equal(reason, 'too far');
    assert.equal(sections[0].state, 'open', 'a failure never reads as unknown');
    assert.equal(points.length, 2);
    assert.deepEqual([...did.reread[0]], ['stanton']);
}

{
    const { measurement, did } = await measured('ab', {
        ask: (points, count) => (count === 1 ? refusal(503) : answered(points)),
    });
    assert.equal(measurement.view().state, 'failed');
    assert.equal(did.reread.length, 0);
    measurement.measure();
    await settle();
    assert.equal(measurement.view().total.metres, 1e6, 'a second try brings the values');
}

{
    const { measurement, did } = await measured('abc', {
        ask: (points, count) => (count === 2 ? refusal(429, { retryAfter: 7 }) : answered(points)),
    });
    assert.equal(measurement.view().state, 'limited');
    assert.equal(measurement.view().sections[0].state, 'known', 'the last result stays');
    assert.equal(did.waits[0].seconds, 7);
    did.waits[0].run();
    await settle();
    assert.equal(measurement.view().total.metres, 2e6);

    measurement.end();
    assert.equal(did.stored.at(-1), null, 'an ended measurement is forgotten');
}

{
    const { measurement, did } = await measured('abc', {
        ask: (points, count) => (count === 2 ? refusal(429) : answered(points)),
    });
    measurement.takeBack();
    assert.equal(did.waits[0].stopped, true, 'a change takes the place of the waiting request');
}

{
    const release = [];
    const { measurement } = await measured('abc', {
        ask: (points, count) =>
            new Promise((resolve) =>
                release.push(() => resolve(count === 1 ? refusal(503) : answered(points))),
            ),
    });
    release[1]();
    await settle();
    release[0]();
    await settle();
    assert.equal(measurement.view().total.metres, 2e6);
    assert.equal(measurement.view().state, 'rest', 'an answer that comes too late changes nothing');
}

{
    const { measurement, did, world } = chainOf({ state: 'loading' });
    const stored = [
        { id: 'a', name: 'Old name', systemId: 'stanton' },
        { id: 'gone', name: 'Lost', systemId: 'stanton' },
        { id: 'b', name: 'Place b', systemId: 'stanton' },
        { id: 'c', name: 'Place c', systemId: 'stanton' },
    ];
    measurement.start(stored);
    await settle();
    assert.equal(did.asked.length, 0, 'nothing is asked before the points are compared');
    assert.equal(measurement.view().state, 'asked');
    world.state = 'failed';
    assert.equal(measurement.view().state, 'failed', 'points that cannot be read are a failure');
    world.state = 'ready';
    measurement.compare();
    await settle();
    assert.equal(measurement.view().points[0].name, 'Place a');
    assert.equal(measurement.view().points[1].state, 'missing');
    assert.deepEqual(did.asked, ['bc']);
}

{
    const { measurement } = await measured('ab', {
        ask: () => ({
            ...answered(['a', 'b']),
            measured: { sections: [{ status: 'UNKNOWN', metres: null, gap: 'NO_DISTANCE' }] },
        }),
    });
    const { sections, total } = measurement.view();
    assert.equal(sections[0].state, 'unknown');
    assert.deepEqual({ ...total }, { state: 'unknown', metres: null, seconds: null });
}

{
    const point = (id, letter, state = 'there') => ({ id, name: id, letter, state });
    const view = {
        points: [point('a', 'A'), point('b', 'B'), point('c', 'C', 'missing'), point('d', 'D')],
        sections: [
            {
                state: 'known',
                section: known(12_500_000_000, {
                    seconds: 125,
                    path: [
                        { starmapObjectId: 'a' },
                        { gateway: 'No marker' },
                        { starmapObjectId: 'gate' },
                        { starmapObjectId: 'exit' },
                        { starmapObjectId: 'b' },
                    ],
                    steps: [
                        { kind: 'JUMP' },
                        { kind: 'JUMP' },
                        { kind: 'TUNNEL' },
                        { kind: 'ARC' },
                    ],
                }),
            },
            { state: 'broken', section: null },
            { state: 'broken', section: null },
        ],
    };
    const { paths, badges, single, named } = measureLayer(view, true);
    assert.equal(paths.length, 1, 'the line breaks off at a missing point');
    assert.deepEqual([...paths[0].points], ['a', 'gate', 'exit', 'b']);
    assert.deepEqual([...paths[0].ways], ['line', 'tunnel', 'arc']);
    assert.equal(paths[0].look, 'measure');
    assert.match(paths[0].label, /^about12,5 Gm · 2:05 min$/);
    assert.deepEqual(
        [...badges].map(({ text }) => text),
        ['A', 'B', 'D'],
    );
    assert.deepEqual([...single], ['a', 'b', 'd']);
    assert.deepEqual([...named], ['a', 'b', 'd'], 'a narrow page names the points alone');
    assert.equal(measureLayer(view, false).named, undefined);

    const gap = measureLayer(
        { points: view.points.slice(0, 2), sections: [{ state: 'unknown', section: {} }] },
        false,
    );
    assert.equal(gap.paths[0].state, 'unknown');
    assert.match(gap.paths[0].label, /^measure\.unknown/);
}

{
    assert.equal(flightText(42.4), '42 s');
    assert.equal(flightText(59.6), '1:00 min');
    assert.equal(flightText(3_725), '1:02:05 h');
    assert.equal(wayText(750), 'about750 m');
    assert.equal(wayText(999_960), 'about1 Mm', 'a rounded value never reads as 1,000 of a unit');
    assert.equal(wayText(1_234_000), 'about1,2 Mm');
}

/** Answers every section with a flown path beside a longer straight line. */
const flown = ({ points }) =>
    Promise.resolve({
        ok: true,
        status: 200,
        body: {
            sections: points.slice(1).map((to, at) =>
                known(2_000_000, {
                    straightMetres: 1_500_000,
                    path: [{ starmapObjectId: points[at] }, { starmapObjectId: to }],
                    steps: [{ kind: 'JUMP', metres: 2_000_000 }],
                }),
            ),
        },
    });

const panelOf = (page) => page.element('starmap-measure-body').markup;

for (const view of ['top', 'schema', 'globe']) {
    const tab = new Map();
    const page = await openIn(view, { measure: flown, tab });
    assert.equal(page.view(), `view.${view}{0}`);
    const toggle = page.element('starmap-measure-toggle');
    assert.equal(page.element('starmap-measure').hidden, true);
    await page.click('starmap-list', { mapId: 'stanton' });
    toggle.fire('click');
    await page.rest();
    assert.equal(toggle.getAttribute('aria-pressed'), 'true');
    assert.equal(page.element('starmap-measure').hidden, false);
    assert.match(page.voice(), /measure\.started/);
    assert.match(panelOf(page), /measure\.first/);

    await page.click('starmap-list', { mapId: 'twin-a' });
    assert.match(page.voice(), /A: twin-a/);
    assert.equal(page.element('starmap-details').hidden, true, 'measuring opens no details');
    await page.click('starmap-list', { mapId: 'twin-a' });
    assert.match(page.voice(), /measure\.same/);
    assert.match(panelOf(page), /measure\.same/);
    await page.click('starmap-list', { mapId: 'lorville' });
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.deepEqual(page.measured.at(-1), ['twin-a', 'lorville', 'twin-b']);
    assert.match(page.voice(), /measure\.total/, 'the total is said once it is there');
    assert.match(panelOf(page), /about2 Mm/);
    assert.match(panelOf(page), /measure\.straight/, 'the straight line stands beside the path');
    assert.equal((panelOf(page).match(/data-measure-point=/g) || []).length, 3);
    for (const letter of 'AC') {
        assert.match(page.drawing.markup, new RegExp(`>${letter}<`), 'the map carries the letters');
    }

    const again = await openIn(view, { measure: flown, tab });
    assert.equal(again.element('starmap-measure').hidden, false, 'a reload keeps the chain');
    assert.deepEqual(again.measured.at(-1), ['twin-a', 'lorville', 'twin-b']);
    const other = await open({ measure: flown });
    assert.equal(other.element('starmap-measure').hidden, true, 'a new tab starts without one');

    await page.click('starmap-measure-body', { measureDo: 'back' });
    assert.equal((panelOf(page).match(/data-measure-point=/g) || []).length, 2);
    assert.match(page.voice(), /measure\.taken.*measure\.total/, 'the shorter total is said');

    let stopped = 0;
    page.element('starmap').fire('keydown', {
        key: 'Escape',
        preventDefault: () => (stopped += 1),
    });
    await page.rest();
    assert.equal(stopped, 1);
    assert.equal(page.element('starmap-measure').hidden, true, 'Escape ends the measurement');
    assert.equal(toggle.getAttribute('aria-pressed'), 'false');
    assert.equal(tab.size, 0);
    await page.click('starmap-list', { mapId: 'twin-a' });
    assert.equal(page.element('starmap-details').hidden, false, 'a choice selects again');

    await page.click('starmap-details-head', { detailsMeasure: 'twin-a' });
    assert.match(panelOf(page), /twin-a/, 'Von hier messen begins at the place');
    assert.equal(page.element('starmap-details').hidden, true);
}

{
    const height = ({ points }) =>
        Promise.resolve({
            ok: true,
            status: 200,
            body: {
                sections: points.slice(1).map(() =>
                    known(750_000, {
                        seconds: null,
                        untimed: 'HEIGHT',
                        estimates: ['BODY_CENTRE'],
                    }),
                ),
            },
        });
    const page = await open({ measure: height });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    await page.click('starmap-list', { mapId: 'twin-a' });
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.match(panelOf(page), /about750 km/);
    assert.match(panelOf(page), /measure\.untimed\.HEIGHT/, 'a height says why it has no time');
    assert.match(panelOf(page), /measure\.estimate\.BODY_CENTRE/);
}

{
    const page = await open({
        measure: flown,
        overview: () => ({ ...OVERVIEW, maxMeasuringPoints: 2 }),
    });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    for (const mapId of ['twin-a', 'lorville', 'twin-b']) {
        await page.click('starmap-list', { mapId });
    }
    assert.match(page.voice(), /measure\.full2/, 'the page names the limit the server sends');
    assert.equal((panelOf(page).match(/data-measure-point=/g) || []).length, 2);
}

{
    const ownBody = () =>
        Promise.resolve({ ok: false, status: 400, body: { detail: 'not to its own body' } });
    const page = await open({ measure: ownBody });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    await page.click('starmap-list', { mapId: 'twin-a' });
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.match(panelOf(page), /role="alert"><p>not to its own body</, 'a refusal says why');
}

{
    const page = await open({ measure: flown });
    assert.doesNotMatch(page.element('starmap-menu').parts['[data-map-layers]'].markup, /measure/);
    page.element('starmap-measure-toggle').fire('click');
    await page.click('starmap-list', { mapId: 'stanton' });
    await page.click('starmap-list', { mapId: 'hurston' });
    assert.match(page.crumbs(), /aria-current="true">hurston/, 'choosing a body enters it');
    assert.match(panelOf(page), /measure\.body/);
    const [, chain] = panelOf(page).split('measure__actions--chain');
    assert.match(chain, /data-measure-do="end"/);
    assert.doesNotMatch(chain, /data-measure-do="body"/, 'its button scrolls with the points');
    await page.click('starmap-measure-body', { measureDo: 'body' });
    assert.match(page.voice(), /A: hurston/);
}

/** The height of a point, of the way below it and of the total, in pixels. */
const POINT = 44;
const WAY = 34;
const TOTAL = 30;

/** Opens a page whose measurement shows so many pixels of its list, with the style's word for it. */
async function lowPage(clientHeight, shows, measure = flown) {
    const page = await open({ measure });
    const section = page.element('starmap-measure');
    const points = () => (panelOf(page).match(/data-measure-point=/g) || []).length;
    const part = (top, height) => ({
        getBoundingClientRect: () => ({
            top: top() - section.scrollTop,
            bottom: top() + height - section.scrollTop,
        }),
    });
    const newestTop = () => (points() - 1) * (POINT + WAY);
    let scrolled = 0;
    Object.defineProperty(section, 'scrollTop', {
        get: () => scrolled,
        set: (to) => {
            scrolled = Math.max(0, to);
        },
    });
    section.clientHeight = clientHeight;
    section.tokens = { '--measure-shows': shows };
    section.querySelector = (selector) => {
        if (points() === 0) return null;
        if (selector === '.route-list > li:last-child') return part(newestTop, POINT);
        const hasTotal = selector === '.measure__total' && points() > 1;
        return hasTotal ? part(() => newestTop() + POINT, TOTAL) : null;
    };
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    return { page, section };
}

{
    const { page, section } = await lowPage(83, ' newest');
    for (const mapId of ['twin-a', 'lorville', 'twin-b']) {
        await page.click('starmap-list', { mapId });
    }
    const end = 2 * (POINT + WAY) + POINT + TOTAL;
    assert.equal(section.scrollTop, end - 83, 'a new point and the total come into view');
    section.scrollTop = 0;
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.equal(section.scrollTop, 0, 'a refused point leaves the list where the member put it');
}

{
    const { page, section } = await lowPage(59, 'newest');
    await page.click('starmap-list', { mapId: 'twin-a' });
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.equal(section.scrollTop, POINT + WAY, 'without room for both the point stands on top');
}

{
    const { page, section } = await lowPage(83, '');
    await page.click('starmap-list', { mapId: 'twin-a' });
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.equal(section.scrollTop, 0, 'under fixed buttons the first way stays in view');
}

/** Where a list of two points and their total ends when 83 pixels of it show. */
const SECOND_SHOWN = POINT + WAY + POINT + TOTAL - 83;

/** Tells where the list stands once the values came, after it was put to its top meanwhile. */
async function placeAfterAnswer(meanwhile) {
    let answer = () => {};
    const slow = ({ points }) =>
        new Promise((resolve) => {
            answer = () => flown({ points }).then(resolve);
        });
    const { page, section } = await lowPage(83, 'newest', slow);
    await page.click('starmap-list', { mapId: 'twin-a' });
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.equal(section.scrollTop, SECOND_SHOWN);
    meanwhile(section);
    section.scrollTop = 0;
    answer();
    await page.rest();
    return section.scrollTop;
}

for (const [type, event] of [
    ['wheel'],
    ['pointerdown'],
    ['keydown', { key: 'PageUp' }],
    ['focusin', { relatedTarget: {} }],
]) {
    assert.equal(
        await placeAfterAnswer((section) => section.fire(type, event)),
        0,
        `the values do not undo the scrolling of the member after ${type}`,
    );
}
assert.equal(
    await placeAfterAnswer(() => {}),
    SECOND_SHOWN,
    'the newest point comes into view again when its values change the height of the list',
);
assert.equal(
    await placeAfterAnswer((section) => section.fire('focusin', { relatedTarget: null })),
    SECOND_SHOWN,
    'a redraw that gives the focus back is no step of the member',
);

{
    const { page, section } = await lowPage(83, 'newest');
    await page.click('starmap-list', { mapId: 'twin-a' });
    section.clientHeight = 0;
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.equal(section.scrollTop, 0);
    section.clientHeight = 83;
    await page.resize(AREA.width, AREA.height);
    assert.equal(section.scrollTop, SECOND_SHOWN, 'a raised sheet shows the point picked before');
    section.scrollTop = 0;
    section.clientHeight = 84;
    await page.resize(AREA.width, AREA.height);
    assert.equal(section.scrollTop, 0, 'once shown, a new size leaves the list where it is');
}

{
    const { page, section } = await lowPage(83, 'newest');
    const { dataset } = page.element('starmap-places');
    Object.defineProperty(section, 'clientHeight', {
        get: () => (dataset.searching === 'true' ? 0 : 83),
    });
    await page.click('starmap-list', { mapId: 'twin-a' });
    await page.type('twin');
    await page.resize(AREA.width, AREA.height);
    assert.equal(section.clientHeight, 0, 'the search takes the place of the measurement');
    await page.click('starmap-list', { mapId: 'twin-b' });
    await page.resize(AREA.width, AREA.height);
    assert.equal(section.scrollTop, SECOND_SHOWN, 'a hit that became a point comes into view');
}

{
    const page = await open({ measure: flown });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    const letters = () => (panelOf(page).match(/route-badge--measure">[A-J]/g) || []).length;
    await page.press('ArrowRight');
    await page.press('Enter');
    assert.equal(letters(), 1, 'a key on the map appends the object it stands on');
    for (const mapId of ['twin-a', 'twin-b']) {
        assert.match(page.list(), new RegExp(`<button[^>]*data-map-id="${mapId}"`));
        await page.click('starmap-list', { mapId });
    }
    assert.equal(letters(), 3, 'so does a row of the list, which is a button');
    assert.match(panelOf(page), /<button[^>]*data-measure-do="back"/);
    assert.equal(page.element('starmap-details').hidden, true);
    await page.click('starmap-measure-body', { measureDo: 'back' });
    assert.equal(letters(), 2);
    page.element('starmap').fire('keydown', { key: 'Escape' });
    assert.equal(page.element('starmap-measure').hidden, true);
}

{
    const page = await open({ measure: flown, pageWidth: 400 });
    page.element('starmap-measure-toggle').fire('click');
    const field = page.element('starmap-search');
    field.value = 'twin';
    page.element('starmap').fire('keydown', { key: 'Escape', target: field });
    assert.equal(page.element('starmap-measure').hidden, false, 'Escape empties the search first');
    field.value = '';
    page.element('starmap').fire('keydown', { key: 'Escape', target: field });
    assert.equal(page.element('starmap-measure').hidden, true, 'and ends the measurement then');
}

{
    const page = await open({ measure: flown, pageWidth: 375 });
    const panel = page.element('starmap-places');
    const field = page.element('starmap-search');
    const searching = () => panel.dataset.searching;
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    await page.click('starmap-list', { mapId: 'twin-a' });
    assert.equal(searching(), 'false');

    panel.dataset.sheet = 'full';
    page.document.activeElement = field;
    field.fire('focus');
    panel.dataset.sheet = 'half';
    assert.equal(searching(), 'true', 'a lowered sheet keeps the empty field with the focus');
    page.document.activeElement = null;
    field.fire('blur');
    await page.rest();
    assert.equal(searching(), 'false');

    panel.dataset.sheet = 'peek';
    page.document.activeElement = field;
    await page.type('l');
    assert.deepEqual([panel.dataset.sheet, searching()], ['half', 'true'], 'the field stays');
    await page.type('');
    assert.equal(searching(), 'true', 'also emptied, as long as the member stands in it');
    page.document.activeElement = null;
    field.fire('blur');
    assert.equal(searching(), 'true', 'nothing moves under a finger');
    await page.rest();
    assert.equal(searching(), 'false', 'the points are back once the member left the empty field');
    await page.type('twin-a');
    await page.click('starmap-list', { mapId: 'twin-a' });
    assert.match(page.voice(), /measure\.same/);
    assert.deepEqual(
        [field.value, searching()],
        ['twin-a', 'true'],
        'a refused hit keeps the term',
    );

    await page.type('lorville');
    page.element('starmap-list').scrollTop = 90;
    await page.click('starmap-list', { mapId: 'lorville' });
    assert.ok(page.said().some((text) => /B: lorville/.test(text)));
    assert.deepEqual(
        [field.value, searching()],
        ['', 'false'],
        'a hit that became a point ends it',
    );
    assert.match(page.list(), /data-map-id="hurston"/, 'the list shows the level of the point');
    assert.equal(page.element('starmap-list').scrollTop, 0);

    await page.type('hurston');
    await page.click('starmap-measure-body', { measureDo: 'body' });
    assert.deepEqual([field.value, searching()], ['', 'false']);
    await page.click('starmap-measure-body', { measureDo: 'end' });

    await page.type('lorville');
    await page.click('starmap-list', { mapId: 'lorville' });
    assert.equal(field.value, 'lorville', 'without a measurement the hits stay');
    await page.click('starmap-details-head', { detailsMeasure: 'lorville' });
    assert.match(panelOf(page), /lorville/);
    assert.deepEqual([field.value, searching()], ['', 'false'], 'so does the first point');
}

for (const id of ['starmap-measure-avoid', 'starmap-measure-ship']) {
    const page = await open({ measure: flown });
    page.element('starmap-measure-toggle').fire('click');
    page.element('starmap-search').value = 'twin';
    const field = page.element(id);
    field.value = 'on';
    page.element('starmap').fire('keydown', { key: 'Escape', target: field });
    assert.equal(page.element('starmap-measure').hidden, true, `Escape in ${id} ends it`);
}

for (const view of ['top', 'schema', 'globe']) {
    let hidden = false;
    const page = await openIn(view, {
        measure: (payload) =>
            hidden && payload.points.includes('twin-b')
                ? Promise.resolve({ ok: false, status: 400, body: { detail: 'unknown point' } })
                : flown(payload),
        readSystem: () =>
            Promise.resolve(
                hidden
                    ? { ...SYSTEM, objects: SYSTEM.objects.filter(({ id }) => id !== 'twin-b') }
                    : SYSTEM,
            ),
    });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    for (const mapId of ['lorville', 'twin-a', 'twin-b']) {
        await page.click('starmap-list', { mapId });
    }
    hidden = true;
    const before = page.measured.length;
    await page.click('starmap-list', { mapId: 'twin-c' });
    assert.match(panelOf(page), /measure\.missing.*data-measure-remove="2"/s);
    assert.doesNotMatch(panelOf(page), /unknown point/);
    await page.click('starmap-controls', { mapControl: 'reset' });
    const badges = () =>
        [...page.drawing.markup.matchAll(/map-badge__text">([^<]+)</g)].flatMap(([, text]) =>
            text.split(' · '),
        );
    assert.deepEqual(badges().sort(), ['A', 'B', 'D'], `${view} draws the points that are there`);
    assert.equal(page.measured.length, before + 1, 'only the refused request carries the point');
    await page.click('starmap-measure-body', { measureRemove: '2' });
    assert.deepEqual(page.measured.at(-1), ['lorville', 'twin-a', 'twin-c']);
    assert.doesNotMatch(panelOf(page), /measure\.missing/);
    assert.ok(
        page.said().some((text) => /measure\.removed(?!.*measure\.total)/.test(text)),
        'taking out a missing point is said',
    );
}

{
    const page = await open({
        measure: () => Promise.resolve({ ok: false, status: 503, body: null }),
    });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    await page.click('starmap-list', { mapId: 'twin-a' });
    await page.click('starmap-list', { mapId: 'lorville' });
    assert.match(panelOf(page), /role="alert".*measure\.failed.*data-measure-do="retry"/s);
    assert.match(panelOf(page), /twin-a.*lorville/s, 'a failure keeps the chain');
    assert.doesNotMatch(panelOf(page), /measure\.unknown/);
}

{
    const { measurement, did } = await measured('ab');
    measurement.renew();
    assert.equal(measurement.view().sections[0].state, 'asked', 'no value outlives its conditions');
    await settle();
    assert.deepEqual(did.asked, ['ab', 'ab']);
}

{
    const point = (id) => ({ id, name: id, letter: id, state: 'there' });
    const detour = { closed: [], extraSeconds: 10, extraMetres: 1 };
    const path = [{ starmapObjectId: 'a' }, { starmapObjectId: 'x' }, { starmapObjectId: 'b' }];
    const { signs } = measureLayer(
        {
            points: ['a', 'b', 'c'].map(point),
            sections: [
                { state: 'known', section: known(1, { path, detour }) },
                { state: 'known', section: known(1) },
            ],
        },
        false,
    );
    assert.deepEqual(JSON.parse(JSON.stringify(signs)), [
        { on: { from: 'a', to: 'b' }, sign: 'warning' },
    ]);
}

/** A tab that already measures over some places. */
const measuringTab = (ids = ['twin-a', 'twin-b']) =>
    new Map([
        [
            'starmap_measurement',
            JSON.stringify(ids.map((id) => ({ id, name: id, systemId: 'stanton' }))),
        ],
    ]);

{
    const page = await open({
        measure: flown,
        tab: measuringTab(['twin-a', 'lorville', 'twin-b']),
        overview: () => ({ ...OVERVIEW, maxMeasuringPoints: 2 }),
    });
    assert.deepEqual(page.measured, [['twin-a', 'lorville']]);
    assert.match(panelOf(page), /measure\.cut2/, 'the page says why points are gone');
    assert.match(page.voice(), /measure\.cut2/);
    assert.doesNotMatch(panelOf(page), /data-measure-do="retry"/, 'no useless second try');
}

{
    const page = await open({ measure: flown, tab: measuringTab() });
    assert.doesNotMatch(panelOf(page), /measure\.cut/, 'a chain that fits stays whole');
    const before = panelOf(page);
    for (const gone of [{ measureRemove: '2' }, { measurePoint: '2' }]) {
        await page.click('starmap-measure-body', gone);
        assert.equal(panelOf(page), before, 'a button of a point that was cut does nothing');
    }
}

{
    const page = await open({ measure: flown, tab: measuringTab(), address: '?object=lorville' });
    const points = () => (panelOf(page).match(/data-measure-point=/g) || []).length;
    assert.match(page.crumbs(), /stanton/, 'a linked place is brought into view');
    assert.equal(points(), 2, 'and does not become a point');
    assert.equal(page.element('starmap-details').hidden, true);

    await page.click('starmap-list', { mapId: 'hurston' });
    await page.back();
    assert.equal(points(), 2, 'neither does one the member goes back to');
}

{
    const page = await open({ measure: flown, tab: measuringTab(), address: '?object=derelict' });
    const points = () => (panelOf(page).match(/data-measure-point=/g) || []).length;
    assert.match(page.row('derelict'), /derelict/, 'a linked place of a kind that is off shows');
    assert.equal(page.markers('installation').length, 1, 'on the map as well');
    assert.equal(points(), 2, 'and does not become a point');
    await page.step('equipment:REFINERY');
    assert.match(page.row('derelict'), /derelict/, 'no filter hides it');
    await page.click('starmap-list', { mapId: 'derelict' });
    assert.equal(points(), 3, 'the member can make it one');
    await page.click('starmap-measure-body', { measureDo: 'back' });
    assert.equal(page.row('derelict'), '', 'a choice of the member lets the linked place go');
}

{
    const page = await open({ measure: flown, tab: measuringTab(), address: '?object=derelict' });
    page.element('starmap-measure-toggle').fire('click');
    await page.rest();
    assert.match(page.row('derelict'), /derelict/, 'it outlasts the measurement');
    await page.click('starmap-crumbs', { mapLevel: 'stanton' });
    await page.click('starmap-list', { mapId: 'hurston' });
    assert.equal(page.row('derelict'), '', 'but no other level');
}

{
    const tab = measuringTab();
    const page = await open({ measure: flown, tab, address: '?object=hurston&tab=overview' });
    assert.match(page.crumbs(), /aria-current="true">hurston/);
    assert.equal(page.element('starmap-details').hidden, true, 'measuring opens no details');
}

{
    const page = await open({ measure: flown });
    await page.click('starmap-list', { mapId: 'stanton' });
    const head = () => page.element('starmap-details-head').markup;
    await page.click('starmap-list', { mapId: 'stanton' });
    assert.doesNotMatch(head(), /data-details-measure/, 'nobody measures from a star system');
    await page.click('starmap-list', { mapId: 'hurston' });
    await page.click('starmap-list', { mapId: 'hurston' });
    assert.match(head(), /data-details-measure="hurston"/);
    await page.click('starmap-details-head', { detailsMeasure: 'hurston' });
    assert.match(panelOf(page), /hurston/, 'measuring begins at the planet');
    assert.equal(page.element('starmap-details').hidden, true);
}

{
    const page = await open({ measure: flown });
    page.element('starmap-measure-toggle').fire('click');
    const { '.map-menu__panel': panel } = page.filter;
    panel.hidden = false;
    let taken = false;
    page.element('starmap-filter').fire('keydown', {
        key: 'Escape',
        preventDefault: () => (taken = true),
    });
    assert.equal(panel.hidden, true);
    page.element('starmap').fire('keydown', { key: 'Escape', defaultPrevented: taken });
    assert.equal(page.element('starmap-measure').hidden, false, 'Escape closes the menu alone');
}
{
    let checksum = 'a';
    const page = await open({
        measure: flown,
        tab: measuringTab(),
        overview: () => ({ ...OVERVIEW, systems: [{ ...OVERVIEW.systems[0], checksum }] }),
        readSystem: () =>
            Promise.resolve({
                ...SYSTEM,
                checksum,
                objects:
                    checksum === 'a'
                        ? SYSTEM.objects
                        : SYSTEM.objects.filter(({ id }) => id !== 'twin-b'),
            }),
    });
    await page.click('starmap-list', { mapId: 'stanton' });
    const before = page.measured.length;
    checksum = 'b';
    await page.changed('catalogue', ['starmap']);
    page.element('starmap-updates').fire('click', {});
    await page.rest();
    assert.match(panelOf(page), /measure\.missing/, 'a point that is gone from the map says so');
    await page.click('starmap-measure-body', { measureRemove: '1' });
    await page.click('starmap-list', { mapId: 'lorville' });
    assert.ok(page.measured.length > before, 'the way is measured on the new map');
    assert.deepEqual(page.measured.at(-1), ['twin-a', 'lorville']);
}
{
    const page = await open({ measure: flown });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    await page.click('starmap-list', { mapId: 'stanton' });
    assert.equal(page.element('starmap-details').hidden, true, 'no area opens while measuring');
    await page.click('starmap-list', { mapId: 'lorville' });
    await page.click('starmap-crumbs', { mapLevel: 'stanton' });
    await page.step('equipment:REFINERY');
    assert.match(page.row('hurston'), /hurston/, 'the body of a measuring point stays listed');
    assert.equal(page.row('twin-a'), '');
}
const SHIPS = {
    own: [{ id: 'mine', shipTypeId: 'gladius', name: 'Alpha', typeName: 'Gladius' }],
    types: [
        { id: 'gladius', name: 'Gladius' },
        { id: 'pisces', name: 'Pisces' },
    ],
};
const DRIVES = {
    fitKnown: true,
    drives: [
        { id: 'atlas', name: 'Atlas', size: 1, factory: false },
        { id: 'beacon', name: 'Beacon', size: 1, factory: true },
    ],
};
const AVOIDED = {
    connections: [
        {
            gatewayOrbitId: '0e2e0000-0000-4000-8000-000000000001',
            otherGatewayOrbitId: '0e2e0000-0000-4000-8000-000000000002',
        },
    ],
    starSystemIds: ['0e2e0000-0000-4000-8000-000000000003'],
};

/** Answers with a time when a ship is named, and with a detour while something is avoided. */
const timed = ({ points, ship, avoided }) =>
    Promise.resolve({
        ok: true,
        status: 200,
        body: {
            sections: points.slice(1).map(() =>
                known(2_000_000, {
                    seconds: ship ? 90 : null,
                    detour: avoided
                        ? {
                              closed: [
                                  {
                                      firstGateway: 'Stanton Gate',
                                      secondGateway: 'Pyro Gate',
                                      reason: 'AVOIDED_CONNECTION',
                                  },
                              ],
                              extraSeconds: 65,
                              extraMetres: 5,
                          }
                        : null,
                }),
            ),
            drive: ship
                ? {
                      gameItemId: ship.quantumDriveId ?? 'beacon',
                      source: 'FACTORY',
                      estimates: ['SUBSTITUTE_VALUES'],
                  }
                : null,
        },
    });

/** Opens the page and measures between two places of the shown system. */
async function measuring({ view = 'top', stored = {}, ...options } = {}) {
    const page = await openIn(view, {
        measure: timed,
        readShips: () => Promise.resolve(SHIPS),
        readDrives: () => Promise.resolve(DRIVES),
        stored: { view, ...stored },
        ...options,
    });
    await page.click('starmap-list', { mapId: 'stanton' });
    page.element('starmap-measure-toggle').fire('click');
    await page.click('starmap-list', { mapId: 'twin-a' });
    await page.click('starmap-list', { mapId: 'lorville' });
    return page;
}

{
    const page = await measuring();
    assert.deepEqual(page.conditions.at(-1), {}, 'without a ship only the distance is asked for');
    assert.doesNotMatch(panelOf(page), /measure\.flightOnly|measure\.drive/);
    const field = page.element('starmap-measure-ship');
    assert.equal(field.disabled, false);
    assert.equal(field.noResultsText, 'measure.ship.none{0}', 'the field finds ships, not users');
    assert.match(field.markup, /value="own:mine">measure\.ship\.own/);
    assert.match(field.markup, /value="type:pisces">Pisces/);
    assert.equal(page.element('starmap-measure-drive-field').hidden, true);

    await page.change('starmap-measure-ship', {
        id: 'starmap-measure-ship',
        value: 'type:gladius',
    });
    assert.deepEqual(page.conditions.at(-1), { ship: { shipTypeId: 'gladius' } });
    assert.ok(
        page.asked.some((url) => url.endsWith('/measurements/drives?shipTypeId=gladius')),
        'the ship type stands in the query string, which no log line carries',
    );
    assert.match(panelOf(page), /measure\.total[^<]*1:30 min/);
    assert.match(panelOf(page), /measure\.flightOnly/);
    assert.match(panelOf(page), /measure\.drive\.used/);
    assert.match(panelOf(page), /measure\.drive\.SUBSTITUTE_VALUES/);
    assert.equal(page.element('starmap-measure-drive-field').hidden, false);
    const { markup } = page.element('starmap-measure-drive');
    assert.match(markup, /value="">measure\.drive\.factory/);
    assert.match(markup, /value="atlas">Atlas, measure\.drive\.size1</);

    await page.change('starmap-measure-drive', { id: 'starmap-measure-drive', value: 'atlas' });
    assert.deepEqual(page.conditions.at(-1), {
        ship: { shipTypeId: 'gladius', quantumDriveId: 'atlas' },
    });
    assert.deepEqual(page.remembered().measure.ship, {
        own: null,
        type: 'gladius',
        drive: 'atlas',
    });

    await page.change('starmap-measure-ship', { id: 'starmap-measure-ship', value: 'own:mine' });
    assert.deepEqual(page.conditions.at(-1), { ship: { hangarShipId: 'mine' } });
    await page.change('starmap-measure-ship', { id: 'starmap-measure-ship', value: '' });
    assert.deepEqual(page.conditions.at(-1), {});
    assert.equal(page.remembered().measure.ship, null);
}

{
    const page = await measuring();
    const ship = (value) =>
        page.change('starmap-measure-ship', { id: 'starmap-measure-ship', value });
    const drive = page.element('starmap-measure-drive');
    for (const next of ['type:pisces', 'own:mine', 'type:gladius']) {
        await ship('type:gladius');
        await page.change('starmap-measure-drive', { id: 'starmap-measure-drive', value: 'atlas' });
        assert.equal(drive.value, 'atlas');
        await ship(next);
        assert.equal(page.conditions.at(-1).ship.quantumDriveId, undefined);
        assert.equal(drive.value, '', 'another ship shows its own drive');
    }
    await page.change('starmap-measure-drive', { id: 'starmap-measure-drive', value: 'atlas' });
    await ship('');
    await ship('type:gladius');
    assert.equal(drive.value, '', 'so does a ship chosen after none');
}

{
    const page = await measuring({
        measure: ({ points }) =>
            Promise.resolve({
                ok: true,
                status: 200,
                body: {
                    sections: points
                        .slice(1)
                        .map((_, at) => known(5, at === 0 ? { seconds: 90 } : { untimed: 'STAR' })),
                    drive: { gameItemId: 'beacon', source: 'FACTORY', estimates: [] },
                },
            }),
        stored: { measure: { ship: { type: 'pisces' } } },
    });
    await page.click('starmap-list', { mapId: 'twin-b' });
    assert.doesNotMatch(page.voice(), /1:30/, 'the total has no time');
    assert.match(panelOf(page), /measure\.flightOnly/, 'the time of a section says what it is');
}

{
    const page = await measuring({ avoided: AVOIDED });
    const field = page.element('starmap-measure-avoid');
    field.checked = true;
    await page.change('starmap-measure-avoid', {});
    const fewer = { ...AVOIDED, starSystemIds: [] };
    await page.avoidElsewhere(fewer);
    assert.deepEqual(page.conditions.at(-1), { avoided: fewer }, 'another tab changes the way');
    await page.avoidElsewhere({ connections: [], starSystemIds: [] });
    assert.match(page.element('starmap-measure-avoid-hint').markup, /measure\.avoid\.none/);
}

{
    const page = await measuring({ avoided: AVOIDED });
    const before = page.measured.length;
    await page.avoidElsewhere({ ...AVOIDED, starSystemIds: [] });
    assert.equal(page.measured.length, before, 'no value rests on them while the switch is off');
    assert.match(page.element('starmap-measure-avoid-hint').markup, /measure\.avoid\.hint1/);
}

{
    const closed = [{ firstGateway: 'A', secondGateway: 'B', reason: 'SHIP_SIZE' }];
    const page = await measuring({
        measure: ({ points }) =>
            Promise.resolve({
                ok: true,
                status: 200,
                body: {
                    sections: points.slice(1).map(() =>
                        known(5, {
                            untimed: 'STAR',
                            detour: { closed, extraSeconds: null, extraMetres: -2_000_000 },
                        }),
                    ),
                    drive: { gameItemId: 'beacon', source: 'FACTORY', estimates: [] },
                },
            }),
        stored: { measure: { ship: { type: 'pisces' } } },
    });
    assert.match(panelOf(page), /measure\.detour\.shorterabout2 Mm/, 'a detour without a time');
    assert.doesNotMatch(panelOf(page), /measure\.flightOnly/, 'nothing is timed');
}

{
    const { gatewayOrbitId } = AVOIDED.connections[0];
    const page = await measuring({
        avoided: {
            connections: [...AVOIDED.connections, { gatewayOrbitId, otherGatewayOrbitId: 'g2' }],
            starSystemIds: ['pyro', 7, ...AVOIDED.starSystemIds],
        },
        stored: { measure: { ship: null, avoid: true } },
    });
    assert.deepEqual(page.conditions.at(-1), { avoided: AVOIDED }, 'a broken id is left out');
}

{
    const stored = (ship) => ({ measure: { ship, avoid: false } });
    const kept = await measuring({ stored: stored({ own: 'mine', drive: 'atlas' }) });
    assert.deepEqual(kept.conditions[0], {
        ship: { hangarShipId: 'mine', quantumDriveId: 'atlas' },
    });
    assert.equal(kept.element('starmap-measure-ship').value, 'own:mine', 'the choice is shown');
    assert.equal(kept.element('starmap-measure-drive').value, 'atlas');
    assert.match(
        kept.element('starmap-measure-drive').markup,
        /value=""[^>]*>measure\.drive\.own/,
        'an own ship may fly another drive than the one ex works',
    );
    const sold = await measuring({ stored: stored({ own: 'sold', drive: 'atlas' }) });
    assert.deepEqual(sold.conditions[0], {}, 'a remembered ship that is gone is dropped');
    assert.equal(sold.remembered().measure.ship, null);
    const misfit = await measuring({ stored: stored({ type: 'pisces', drive: 'large' }) });
    assert.deepEqual(misfit.conditions[0], { ship: { shipTypeId: 'pisces' } });
}

for (const view of ['top', 'schema', 'globe']) {
    const page = await measuring({ avoided: AVOIDED, view });
    await page.click('starmap-crumbs', { mapLevel: 'stanton' });
    const warned = () => /map-warning"/.test(page.drawing.markup);
    assert.equal(page.view(), `view.${view}{0}`);
    assert.equal(warned(), false);
    assert.deepEqual(page.conditions.at(-1), {}, 'the switch starts off');
    assert.doesNotMatch(panelOf(page), /measure\.detour/);
    assert.match(page.element('starmap-measure-avoid-hint').markup, /measure\.avoid\.hint2/);
    const field = page.element('starmap-measure-avoid');
    field.checked = true;
    await page.change('starmap-measure-avoid', {});
    assert.deepEqual(page.conditions.at(-1), { avoided: AVOIDED });
    assert.match(panelOf(page), /route-warning.*measure\.detour.*measure\.detour\.longer/s);
    assert.match(panelOf(page), /measure\.closed\.AVOIDED_CONNECTION/);
    assert.equal(page.remembered().measure.avoid, true);
    assert.equal(warned(), true, `${view} marks the detour on its way`);
    field.checked = false;
    await page.change('starmap-measure-avoid', {});
    assert.deepEqual(page.conditions.at(-1), {});
    assert.doesNotMatch(panelOf(page), /measure\.detour/);
}

{
    const page = await measuring();
    const before = page.measured.length;
    page.element('starmap-measure-avoid').checked = true;
    await page.change('starmap-measure-avoid', {});
    assert.equal(page.measured.length, before, 'nothing avoided changes no value');
    assert.match(page.element('starmap-measure-avoid-hint').markup, /measure\.avoid\.none/);
}

{
    let down = true;
    const page = await measuring({
        readShips: () => (down ? Promise.reject(new Error('down')) : Promise.resolve(SHIPS)),
    });
    const note = page.element('starmap-measure-ship-note');
    assert.match(note.markup, /role="alert".*measure\.lost\.ships.*data-measure-reload/s);
    assert.match(panelOf(page), /about2 Mm/, 'distances are measured without the ships');
    down = false;
    await page.click('starmap-measure-ship-note', { measureReload: '' });
    assert.doesNotMatch(note.markup, /alert/);
    assert.equal(page.element('starmap-measure-ship').disabled, false);
}

/** A read that answers when it is told to. */
function held() {
    const waiting = [];
    return {
        read: (id) => new Promise((resolve, reject) => waiting.push({ id, resolve, reject })),
        waiting,
    };
}

{
    const tab = new Map();
    const stored = { measure: { ship: { own: 'mine', drive: 'atlas' }, avoid: false } };
    await measuring({ tab, stored });
    const [ships, drives] = [held(), held()];
    const page = await open({
        measure: timed,
        readShips: ships.read,
        readDrives: drives.read,
        tab,
        stored,
    });
    assert.equal(page.measured.length, 0, 'a remembered ship is compared before it is used');
    ships.waiting[0].resolve(SHIPS);
    await page.rest();
    assert.equal(page.measured.length, 0, 'and so is a remembered drive');
    drives.waiting[0].resolve({ fitKnown: true, drives: [DRIVES.drives[1]] });
    await page.rest();
    assert.deepEqual(page.conditions, [{ ship: { hangarShipId: 'mine' } }]);
}

{
    const drives = held();
    const page = await measuring({ readDrives: drives.read });
    const pick = (value) =>
        page.change('starmap-measure-ship', { id: 'starmap-measure-ship', value });
    for (const type of ['gladius', 'pisces', 'gladius', 'pisces']) await pick(`type:${type}`);
    assert.deepEqual(
        drives.waiting.map(({ id }) => id),
        ['gladius', 'pisces', 'gladius', 'pisces'],
    );
    drives.waiting[3].resolve({ fitKnown: true, drives: [DRIVES.drives[1]] });
    await page.rest();
    drives.waiting[0].resolve(DRIVES);
    drives.waiting[2].reject(new Error('down'));
    await page.rest();
    await page.change('starmap-measure-avoid', {});
    const { markup } = page.element('starmap-measure-drive');
    assert.doesNotMatch(markup, /Atlas/, 'the drives of a ship chosen before come too late');
    assert.doesNotMatch(page.element('starmap-measure-ship-note').markup, /alert/);
}

{
    let down = true;
    const page = await measuring({
        readDrives: () => (down ? Promise.reject(new Error('down')) : Promise.resolve(DRIVES)),
        stored: { measure: { ship: { type: 'gladius' } } },
    });
    const note = page.element('starmap-measure-ship-note');
    assert.match(note.markup, /measure\.lost\.drives.*data-measure-reload/s);
    assert.equal(page.element('starmap-measure-drive-field').hidden, true);
    down = false;
    await page.click('starmap-measure-ship-note', { measureReload: '' });
    assert.doesNotMatch(note.markup, /alert/);
    assert.match(page.element('starmap-measure-drive').markup, /Atlas/);
}

{
    const page = await measuring({
        readDrives: () => Promise.resolve({ fitKnown: false, drives: DRIVES.drives }),
        measure: ({ points }) =>
            Promise.resolve({
                ok: true,
                status: 200,
                body: { sections: points.slice(1).map(() => known(5)), drive: null },
            }),
        stored: { measure: { ship: { type: 'pisces' } } },
    });
    assert.match(page.element('starmap-measure-ship-note').markup, /measure\.drive\.unchecked/);
    assert.match(panelOf(page), /measure\.drive\.none/);
}

console.log('ok - measuring on the starmap');
