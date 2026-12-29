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

/** Tests of what each edit asks for and what its answer becomes (REQ-TRADE-048 to REQ-TRADE-064). */

import assert from 'node:assert/strict';
import test from 'node:test';
import { CHOICES, job, load, NO_RATINGS, route, SHIPS, stop, trade } from './route-harness.mjs';

const { RouteChoices, RouteEditor, changeBlock, draftOf, stateOf, timeline, workOf } = load(
    ['route-choices', 'route-editor', 'route-timeline', 'route-changes'],
    ['RouteChoices', 'RouteEditor', 'changeBlock', 'draftOf', 'stateOf', 'timeline', 'workOf'],
);

const EXPIRED = { status: 404, body: { code: 'TRADE_ROUTE_JOB_EXPIRED' } };

/** Builds a route over terminals. */
const over = (ids, extra) =>
    route(
        ids.map((id) => stop(id, [])),
        extra,
    );

/** Builds an editor on a computed route whose requests are answered in their order. */
function desk(shown, answers = [], request = {}) {
    const asked = [];
    const heard = { steps: 0, refused: [], failed: [], drafts: [] };
    const work = workOf(draftOf(request));
    work.job = job([shown, over(['c', 'a'])]);
    work.asked = draftOf(request);
    const editor = new RouteEditor(work, new RouteChoices(CHOICES, SHIPS), {
        fetch: {
            write: async ({ url, payload, onError }) => {
                asked.push({
                    url: url.replace('/api/proxy/trade-routes/jobs/', ''),
                    payload,
                });
                const { status = 202, body = {} } = answers.shift() ?? {};
                if (status < 400) return { ok: true, body };
                onError(status, body, { headers: new Map() });
                return { ok: false };
            },
            getJson: async () => answers.shift(),
        },
        later: () => 0,
        cancel: () => {},
        changeDraft: (change) => {
            work.draft = change(work.draft);
        },
        onStep: () => {
            heard.steps += 1;
        },
        onWaiting: () => {},
        onRefused: (refusal) => heard.refused.push(refusal),
        onFailed: (text) => heard.failed.push(text),
    });
    return { editor, work, asked, heard };
}

/** Lets every waiting answer arrive. */
const settle = () => new Promise((resolve) => setImmediate(resolve));

const edited = (ids, extra) => ({
    body: job([over(ids, extra)], { id: 'edit', kind: 'REPLAN' }),
});

const ids = (stops) => stops.map(({ terminalId }) => terminalId).join('');

const hull = { shipTypeId: 'hull', hangarShipId: 'mine' };
const cutlass = { shipTypeId: 'cutlass' };

/** Re-plans a convoy with the given shares and the profits of its previous plan. */
function convoy(ships, shares, profitPerShip, cautiousProfitPerShip) {
    const answer = edited(['a', 'b'], {
        ships: shares,
        change: { before: { profitPerShip, cautiousProfitPerShip }, lines: [] },
    });
    answer.body.ships = ships;
    return answer;
}

/** Renders the comparison at the editor's current step. */
function comparison(editor) {
    return String(
        changeBlock({
            job: editor.state().job,
            route: editor.route(),
            choices: editor.choices,
            editing: editor.controls(),
        }),
    );
}

test('a smaller fleet keeps the departed ship and names the remaining one with its own profit', async () => {
    const answer = convoy(
        [cutlass],
        [{ profit: 80, cautious: { profit: -5 } }],
        [100, 50],
        [60, 50],
    );
    const { editor, work } = desk(over(['a', 'b']), [answer]);
    work.job.ships = [hull, cutlass];
    editor.act('replan');
    await settle();

    const text = comparison(editor);
    assert.match(text, /1 · Rosi \(Hull C\) 100 aUEC .*?cautious&lt;60 aUEC/);
    assert.match(text, /2 · Cutlass 50 aUEC/);
    assert.match(text, /Cutlass 80 aUEC .*?class="text-warning">cautious&lt;-5 aUEC/);
    assert.doesNotMatch(text, /100 aUEC → 80 aUEC/);
});

test('only an unchanged fleet compares profits by position, including after undo and redo', async () => {
    const ships = [{ ...hull, hangarShipId: 'other' }, cutlass];
    const { editor, work } = desk(over(['a', 'b']), [
        convoy(ships, [{ profit: 90 }, { profit: 60 }], [100, 50]),
        convoy(ships, [{ profit: 110 }, { profit: 55 }], [90, 60]),
    ]);
    editor.choices.ownById.set('other', { ...SHIPS.own[0], id: 'other', name: 'Lili' });
    work.job.ships = [hull, cutlass];
    editor.act('replan');
    await settle();
    const changed = comparison(editor);
    assert.match(changed, /1 · Rosi \(Hull C\) 100 aUEC/);
    assert.match(changed, /1 · Lili \(Hull C\) 90 aUEC/);
    assert.doesNotMatch(changed, /100 aUEC → 90 aUEC/);

    editor.act('replan');
    await settle();
    const same = comparison(editor);
    assert.match(same, /1 · Lili \(Hull C\) 90 aUEC → 110 aUEC \(\+20 aUEC\)/);
    assert.match(same, /2 · Cutlass 60 aUEC → 55 aUEC \(−5 aUEC\)/);
    editor.act('undo');
    assert.equal(comparison(editor), changed);
    editor.act('redo');
    assert.equal(comparison(editor), same);
});

test('swapping two catalogue ships of one type keeps the profits on their own plans', async () => {
    const first = { ...cutlass, plannedScu: 6, values: { scu: 46, drive: { itemId: 'a' } } };
    const second = { ...cutlass, plannedScu: 46, values: { scu: 46, drive: { itemId: 'b' } } };
    const entries = [
        { ...cutlass, quantumDriveId: 'a', reservedScu: 40 },
        { ...cutlass, quantumDriveId: 'b', reservedScu: 0 },
    ];
    const answer = convoy([second, first], [{ profit: 500 }, { profit: 70 }], [60, 460]);
    answer.body.request.ships = entries.toReversed();
    const { editor, work } = desk(over(['a', 'b']), [answer]);
    work.job.ships = [first, second];
    work.job.request.ships = entries;
    editor.act('replan');
    await settle();

    const text = comparison(editor);
    assert.match(text, /1 · Cutlass 60 aUEC .*?2 · Cutlass 460 aUEC/);
    assert.match(text, /1 · Cutlass 500 aUEC .*?2 · Cutlass 70 aUEC/);
    assert.doesNotMatch(text, /60 aUEC → 500 aUEC/);
});

test('swapping only the budgets of two catalogue entries also separates the plans', async () => {
    const entries = [100, 200].map((startingCapital) => ({
        ...cutlass,
        count: 2,
        startingCapital,
    }));
    const ships = Array.from({ length: 4 }, () => ({ ...cutlass }));
    const answer = convoy(
        ships,
        [90, 90, 50, 50].map((profit) => ({ profit })),
        [40, 40, 80, 80],
    );
    answer.body.request.ships = entries.toReversed();
    const { editor, work } = desk(over(['a', 'b']), [answer]);
    work.job.ships = ships;
    work.job.request.ships = entries;
    editor.act('replan');
    await settle();

    const text = comparison(editor);
    assert.match(text, /1 · Cutlass 40 aUEC .*?3 · Cutlass 80 aUEC/);
    assert.doesNotMatch(text, /40 aUEC → 90 aUEC/);
});

test('copied ships of one type can differ by box sizes or crafted values of the same drive', async () => {
    const copied = (containerSizes, driveSpeed) => ({
        ...cutlass,
        plannedScu: 46,
        values: { scu: 46, containerSizes, drive: { itemId: 'a', values: { driveSpeed } } },
    });
    const first = copied([1, 2], 10000);
    for (const other of [copied([1, 4], 10000), copied([1, 2], 15000)]) {
        const answer = convoy([other, first], [{ profit: 90 }, { profit: 50 }], [40, 80]);
        const { editor, work } = desk(over(['a', 'b']), [answer]);
        work.job.ships = [first, other];
        editor.act('replan');
        await settle();

        assert.doesNotMatch(comparison(editor), /40 aUEC → 90 aUEC/);
    }
});

test('an unchanged count of one catalogue type keeps the comparison for each ship', async () => {
    const estimated = { ...cutlass, values: { scu: 46, scuEstimated: true } };
    const known = { ...cutlass, values: { scu: 46, scuEstimated: false } };
    const answer = convoy([known, known], [{ profit: 90 }, { profit: 50 }], [80, 40]);
    answer.body.request.ships = [{ ...cutlass, count: 2 }];
    const { editor, work } = desk(over(['a', 'b']), [answer]);
    work.job.ships = [estimated, estimated];
    work.job.request.ships = [{ ...cutlass, count: 2 }];
    editor.act('replan');
    await settle();

    const text = comparison(editor);
    assert.match(text, /1 · Cutlass 80 aUEC → 90 aUEC/);
    assert.match(text, /2 · Cutlass 40 aUEC → 50 aUEC/);
});

test('a different loadout keeps the same hangar ship comparable beside another of its type', async () => {
    const other = { ...hull, hangarShipId: 'other' };
    const refitted = { ...hull, plannedScu: 80, loadout: { loadoutId: 'cargo' } };
    const answer = convoy([refitted, other], [{ profit: 110 }, { profit: 50 }], [80, 40]);
    const { editor, work } = desk(over(['a', 'b']), [answer]);
    work.job.ships = [{ ...hull, plannedScu: 60, loadout: { loadoutId: 'base' } }, other];
    editor.act('replan');
    await settle();

    assert.match(comparison(editor), /1 · Rosi \(Hull C\) 80 aUEC → 110 aUEC/);
});

test('the oldest kept step leaves earlier profits numbered when the previous fleet is gone', async () => {
    const { editor, work } = desk(over(['a', 'b']), [
        convoy([cutlass, hull], [{ profit: 30 }, { profit: 120 }], [100, 50]),
        convoy([cutlass, hull], [{ profit: 60 }, { profit: 90 }], [30, 120]),
    ]);
    work.job.ships = [hull, cutlass];
    editor.history().limit = 1;
    editor.act('replan');
    await settle();
    const reordered = comparison(editor);
    assert.match(reordered, /1 · Rosi \(Hull C\) 100 aUEC.*?2 · Cutlass 50 aUEC/s);
    assert.match(reordered, /1 · Cutlass 30 aUEC.*?2 · Rosi \(Hull C\) 120 aUEC/s);

    editor.act('replan');
    await settle();
    const text = comparison(editor);
    assert.match(text, /ship&lt;.*? 1 30 aUEC.*?ship&lt;.*? 2 120 aUEC/s);
    assert.doesNotMatch(text, /30 aUEC → 60 aUEC/);
});

test('removing a stop plans the others anew and drops the terminal from the request', async () => {
    const { editor, work, asked, heard } = desk(over(['a', 'b', 'c']), [edited(['a', 'c'])], {
        forcedTerminalIds: ['b', 'c'],
    });
    editor.act('remove', { stop: '1' });
    await settle();

    const [{ url, payload }] = asked;
    assert.equal(url, 'replan');
    assert.equal(payload.mode, 'REPLAN');
    assert.deepEqual(payload.edit.base, { jobId: 'job', routeIndex: 0 });
    assert.equal(ids(payload.edit.stops), 'ac');
    assert.deepEqual(payload.edit.request.forcedTerminalIds, ['c']);
    assert.deepEqual(work.draft.forcedTerminalIds, ['c']);
    assert.equal(heard.steps, 1);
    assert.equal(stateOf(work).job.id, 'edit');
    assert.deepEqual(editor.edited(), [0]);
});

test('an edit that leaves the request alone does not send it', async () => {
    const { editor, asked } = desk(over(['a', 'b', 'c']), [edited(['a', 'c'])]);
    editor.act('remove', { stop: '1' });
    await settle();

    assert.equal(asked[0].payload.edit.request, undefined);
});

test('moving a stop asks for the kept plan', async () => {
    const { editor, work, asked } = desk(over(['a', 'b', 'c']), [edited(['b', 'a', 'c'])]);
    editor.act('up', { stop: '1' });
    await settle();

    assert.equal(asked[0].payload.mode, 'KEEP');
    assert.equal(ids(asked[0].payload.edit.stops), 'bac');
    assert.equal(work.edits[0].current().how, 'keep');
});

test('pinning, undo, redo and restore ask for nothing', async () => {
    const { editor, work, asked, heard } = desk(over(['a', 'b', 'c']));
    const pinned = () => editor.route().stops[1].pinned === true;
    editor.act('pin', { stop: '1' });
    assert.equal(pinned(), true);
    editor.act('undo');
    assert.equal(pinned(), false);
    editor.act('redo');
    editor.act('restore');
    assert.equal(pinned(), false);
    editor.act('undo');
    assert.equal(pinned(), true);
    await settle();

    assert.deepEqual(asked, []);
    assert.equal(heard.steps, 5);
    assert.equal(work.job.result.routes[0].stops[1].pinned, undefined);
});

test('a pinned stop of an alternative is searched around on its own base', async () => {
    const { editor, work, asked } = desk(over(['a', 'b']), [edited(['c', 'b'])]);
    work.shown = 1;
    editor.act('pin', { stop: '0' });
    editor.act('optimise');
    await settle();

    assert.equal(asked[0].url, 'optimise');
    assert.deepEqual(asked[0].payload.edit.base, { jobId: 'job', routeIndex: 1 });
    assert.deepEqual(asked[0].payload.edit.stops, [
        { terminalId: 'c', pinned: true },
        { terminalId: 'a', pinned: false },
    ]);
    assert.equal(work.edits[1].current().what, 'optimised');
});

test('a search that finds the same stops says so', async () => {
    const { editor, work } = desk(over(['a', 'b']), [edited(['a', 'b'])]);
    editor.act('optimise');
    await settle();

    assert.equal(work.edits[0].current().what, 'optimisedSame');
});

test('an expired base is planned anew from the request and the stops', async () => {
    const { editor, work, asked, heard } = desk(over(['a', 'b', 'c'], { marks: [{ x: 1 }] }), [
        EXPIRED,
        edited(['b', 'a', 'c']),
    ]);
    editor.act('up', { stop: '1' });
    await settle();

    const { edit, mode } = asked[1].payload;
    assert.equal(edit.base, undefined);
    assert.equal(mode, undefined);
    assert.equal(ids(edit.stops), 'bac');
    assert.equal(edit.request.maxStops, 3);
    assert.deepEqual(edit.marks, [{ x: 1 }]);
    assert.deepEqual(heard.refused, []);
    assert.equal(work.edits[0].current().what, 'renewed');
    assert.equal(work.edits[0].current().how, 'replan');
});

test('a refused edit leaves the route and says why', async () => {
    const { editor, heard, work } = desk(over(['a', 'b']), [{ status: 429, body: { code: 'X' } }]);
    editor.act('replan');
    await settle();

    assert.equal(heard.refused[0].code, 'X');
    assert.equal(editor.pending, null);
    assert.equal(stateOf(work).job.id, 'job');
});

test('an edit without a route names its refusal', async () => {
    const refused = {
        body: job([], { result: { routes: [], refusal: 'TRADE_ROUTE_X' } }),
    };
    const { editor, heard } = desk(over(['a', 'b']), [refused]);
    editor.act('replan');
    await settle();

    assert.match(heard.failed[0], /refused\.TRADE_ROUTE_X/);
    assert.equal(heard.steps, 0);
});

test('a newer edit gives up the running one', async () => {
    const running = {
        body: job([], { id: 'slow', status: 'RUNNING', result: null }),
    };
    const { editor, work, asked } = desk(over(['a', 'b', 'c']), [running, {}, edited(['a', 'c'])]);
    editor.act('replan');
    await settle();
    editor.act('remove', { stop: '1' });
    await settle();

    assert.deepEqual(
        asked.map(({ url }) => url),
        ['replan', 'slow/stop', 'replan'],
    );
    assert.equal(work.edits[0].length, 1);
});

test('only the search for better stops locks the controls', async () => {
    const running = (kind) => ({
        body: job([], { id: 'slow', kind, status: 'RUNNING' }),
    });
    const { editor } = desk(over(['a', 'b', 'c']), [running('REPLAN'), {}, running('OPTIMISE')]);
    editor.act('replan');
    await settle();
    assert.equal(editor.isLocked(), false);
    editor.act('optimise');
    await settle();

    assert.equal(editor.isLocked(), true);
    assert.match(String(editor.controls().bar), /data-route-edit="replan" disabled/);
    assert.match(String(editor.controls().stop(0)), /data-route-edit="pin"[^>]* disabled/);
});

test('a mark keeps the plan and says once it holds', async () => {
    const { editor, asked, work } = desk(over(['a', 'b']), [
        edited(['a', 'b']),
        { status: 400, body: { code: 'X' } },
    ]);
    const trade = { stop: 1, commodityId: 'gold', side: 'SALE' };

    assert.equal(await editor.mark(trade, 4), true);
    assert.equal(asked[0].payload.mode, 'KEEP');
    assert.deepEqual(asked[0].payload.edit.marks, [
        { terminalId: 'b', commodityId: 'gold', side: 'SALE', remainingScu: 4 },
    ]);
    assert.equal(work.edits[0].current().what, 'marked');
    assert.equal(await editor.mark(trade, 0), false);
    assert.equal(editor.earlier().length, 2);
});

test('the controls follow the route', () => {
    const two = desk(over(['a', 'b'])).editor.controls();
    assert.doesNotMatch(String(two.stop(0)), /data-route-edit="remove"/);
    assert.match(String(two.stop(0)), /data-route-edit="up"[^>]* disabled/);
    assert.match(String(two.stop(1)), /data-route-edit="down"[^>]* disabled/);

    const { editor } = desk(over(['a', 'b', 'c', 'a', 'b', 'c', 'a']));
    assert.match(String(editor.controls().stop(1)), /data-route-edit="remove"/);
    assert.match(String(editor.controls().pins), /optimise" disabled title="optimise\.long/);
});

test('the status names the step and the steps that dropped out', () => {
    const { editor } = desk(over(['a', 'b', 'c']));
    assert.equal(editor.status(), null);
    editor.act('pin', { stop: '1' });
    assert.match(String(editor.status().markup), /edit\.step&lt;1\|1&gt;.*how\.none/);
    for (let step = 0; step < 50; step += 1) editor.act('pin', { stop: '1' });

    assert.match(String(editor.status().markup), /edit\.dropped&lt;1/);
    assert.equal(editor.status().tint, 'warning');
});

test('the timeline marks what an edit changed and strikes what it lost', () => {
    const line = (status, commodityId, scuBefore, scuAfter) => ({
        status,
        commodityId,
        commodityName: commodityId,
        buyTerminalId: 'a',
        sellTerminalId: 'b',
        scuBefore,
        scuAfter,
    });
    const change = {
        lines: [
            line('NEW', 'spice', 0, 3),
            line('CHANGED', 'gold', 20, 10),
            line('NOT_SELLABLE_AS_PLANNED', 'tin', 4, 0),
        ],
    };
    const cargo = (side) => [trade(side), trade(side, { commodityId: 'spice', scu: 3 })];
    const shown = route([stop('a', cargo('PURCHASE')), stop('b', cargo('SALE'))], { change });
    const text = String(
        timeline({
            route: shown,
            job: job([shown]),
            choices: new RouteChoices(CHOICES, SHIPS),
            ratings: NO_RATINGS,
        }),
    );

    assert.equal(text.match(/marker\.new/g).length, 2);
    assert.equal(text.match(/marker\.changed/g).length, 2);
    assert.match(text, /before&lt;20 SCU/);
    assert.equal(text.match(/route-cargo--dropped/g).length, 2);
    assert.match(text, /change\.unsellable/);
});

test('an expired base of another tab is planned anew from its own route', async () => {
    const { editor, work, asked } = desk(over(['a', 'b']), [EXPIRED, edited(['b', 'a'])]);
    const ended = editor.ask({
        mode: 'KEEP',
        stops: [{ terminalId: 'b' }, { terminalId: 'a' }],
        what: 'moved',
    });
    work.shown = 1;
    await ended;

    assert.equal(ids(asked[1].payload.edit.stops), 'ba');
    const [step] = work.edits[0].steps;
    assert.deepEqual(
        step.job.result.deviations.stops.map(({ trades }) => trades.length),
        [0, 0],
    );
    assert.equal(work.edits[1], undefined);
});

test('an expired base of another tab without changed stops keeps the stops of its own route', async () => {
    const { editor, work, asked } = desk(over(['a', 'b']), [EXPIRED, edited(['a', 'b'])]);
    const removed = editor.ask({ what: 'replanned' });
    work.shown = 1;
    editor.pending.edit = { ...editor.pending.edit, stops: undefined };
    await removed;

    assert.equal(ids(asked[1].payload.edit.stops), 'ab');
});

test('the buttons of a stop name the stop and the commodity they are about', () => {
    const { editor } = desk(
        route([stop('a', [trade('PURCHASE')]), stop('b', [trade('SALE')])], {
            marks: [
                { terminalId: 'a', commodityId: 'spice', side: 'PURCHASE', remainingScu: 1500 },
            ],
        }),
    );
    const { gap, marks, trade: mark } = editor.controls();

    assert.match(String(gap(1)), /aria-label="insert[^"]*Terminal a/);
    assert.match(
        String(mark({ stop: 1, commodityId: 'gold', side: 'SALE' })),
        /aria-label="[^"]*Gold, Terminal b"/,
    );
    const row = String(marks(0, ['PURCHASE']));
    assert.equal(row.match(/aria-label="[^"]*Spice, Terminal a"/g).length, 2);
    assert.match(row, /1\.500/);
});

test('the pin says by its state whether the stop stays, never by another label', () => {
    const { editor } = desk(over(['a', 'b', 'c']));
    const button = () =>
        /<button[^>]*data-route-edit="pin".*?<\/button>/.exec(String(editor.controls().stop(1)))[0];
    const free = button();
    editor.act('pin', { stop: '1' });

    assert.match(free, /aria-pressed="false"/);
    assert.equal(button(), free.replace('aria-pressed="false"', 'aria-pressed="true"'));
});
