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
 * Regression tests for the page of a shared loadout (REQ-LOADOUT-038, REQ-LOADOUT-041): a choice of
 * what to compare with renders the share anew with its basis, a peer's change keeps it, and no peer
 * hears of it. Taking over offers the ships of the last rendering, and a report carries its sentence.
 * The transport and the sections are recording stand-ins.
 */

import assert from 'node:assert/strict';
import vm from 'node:vm';
import { flattenModule } from './flatten-module.mjs';

const STUBS = {
    '/js/kernel/event-delegation.js':
        'const krtEvents = { on(type, name, handler) { __page.handlers[name] = handler; } };',
    '/js/kernel/krt-fetch.js': 'const krtFetch = {};',
    '/js/kernel/krt-modal.js':
        'const krtModal = { open(id) { __page.shownModal = id; __page.modals.push(`open ${id}`); }, close(id) { __page.shownModal = null; __page.modals.push(`close ${id}`); }, isOpen(id) { return __page.shownModal === id; } };',
    '/js/kernel/krt-page-sections.js': [
        'const krtPageSections = { create(config) { return {',
        '  refresh(section, opts) {',
        '    __page.rendered.push({ section, url: config.pageUrl(), broadcast: opts.broadcast });',
        '    __page.swap();',
        '    return Promise.resolve([!__page.lost]);',
        '  },',
        '  write(opts) { __page.writes.push(opts); return Promise.resolve(__page.answer).then(() => ({ ok: !__page.refused, body: { id: "own" } })); },',
        '}; } };',
    ].join('\n'),
    '/js/kernel/toast.js':
        'function showFrontendErrorToast(m) { __page.errors.push(m); } function showFrontendSuccessToast(m) { __page.successes.push(m); } function showKrtConfirm() {}',
};

/** An element with an id, data, a value and listeners. */
class HTMLElement {
    constructor(id = '', value = '') {
        this.id = id;
        this.value = value;
        this.dataset = {};
        this.listeners = [];
        this.classList = { contains: () => false, toggle() {}, remove() {} };
    }

    addEventListener(type, fn) {
        if (type === 'change') this.listeners.push(fn);
        if (type === 'submit') this.submitted = fn;
    }

    focus() {
        this.focused = true;
    }
}
class HTMLSelectElement extends HTMLElement {
    replaceChildren(...nodes) {
        this.options = nodes;
    }
}
class HTMLInputElement extends HTMLElement {}
class HTMLTemplateElement extends HTMLElement {}
class HTMLFormElement extends HTMLElement {
    constructor(id, fields) {
        super(id);
        this.fields = fields;
        this.elements = { namedItem: (name) => fields[name] || null };
    }

    reset() {
        Object.values(this.fields).forEach((field) => {
            field.value = '';
        });
    }
}
class FormData {
    constructor(form) {
        this.form = form;
    }

    get(name) {
        return this.form.fields[name]?.value ?? null;
    }
}

/** Opens the page with a select whose options the server renders with each answer. */
function open() {
    const container = new HTMLElement('shared-loadout');
    const elements = {
        'shared-loadout': container,
        'loadout-basis': new HTMLSelectElement('loadout-basis'),
        'loadout-take-over-ship': new HTMLSelectElement('loadout-take-over-ship'),
        'loadout-take-over-form': new HTMLFormElement('loadout-take-over-form', {
            name: new HTMLInputElement(),
            shipId: new HTMLSelectElement('ship', 'ada'),
        }),
        'loadout-report-form': new HTMLFormElement('loadout-report-form', {
            text: new HTMLInputElement(),
        }),
    };
    container.dataset.reported = 'Sent.';
    container.dataset.takenOver = 'Taken.';
    const body = new HTMLElement();
    const page = {
        rendered: [],
        handlers: {},
        modals: [],
        errors: [],
        successes: [],
        left: [],
        writes: [],
        swap() {
            if (page.lost) return;
            const { value } = elements['loadout-basis'];
            elements['loadout-basis'] = new HTMLSelectElement('loadout-basis', value);
        },
    };
    const context = vm.createContext({
        __page: page,
        HTMLElement,
        HTMLSelectElement,
        HTMLInputElement,
        HTMLTemplateElement,
        FormData,
        document: {
            body,
            activeElement: body,
            getElementById: (id) => elements[id] || null,
            addEventListener() {},
        },
        location: { pathname: '/loadouts/code/R1KQ', assign: (url) => page.left.push(url) },
        encodeURIComponent,
    });
    vm.runInContext(flattenModule('loadout/shared-loadout.js', STUBS), context);
    const choose = async (value) => {
        const select = elements['loadout-basis'];
        select.value = value;
        container.listeners.forEach((fn) => fn({ target: select }));
        await new Promise((resolve) => setImmediate(resolve));
    };
    return { page, container, elements, choose };
}

const cases = {
    async 'a choice renders the share with its basis, unheard by peers, and keeps the focus'() {
        const { page, elements, choose } = open();
        await choose('own-1');
        assert.equal(
            JSON.stringify(page.rendered),
            '[{"section":"share","url":"/loadouts/code/R1KQ?basis=own-1","broadcast":false}]',
        );
        assert.equal(elements['loadout-basis'].focused, true);
    },
    async 'no comparison is named, since the plain page has one'() {
        const { page, choose } = open();
        await choose('own-1');
        await choose('');
        assert.equal(page.rendered[1].url, '/loadouts/code/R1KQ?compared=false');
    },
    async 'another control inside the share renders nothing'() {
        const { page, container } = open();
        container.listeners.forEach((fn) => fn({ target: new HTMLElement('other') }));
        assert.equal(page.rendered.length, 0);
    },
    async 'taking over offers the ships of the last rendering'() {
        const { page, elements } = open();
        const offer = (ship) => {
            const template = new HTMLTemplateElement('loadout-take-over-ships');
            template.content = { cloneNode: () => ship };
            elements['loadout-take-over-ships'] = template;
        };
        const button = new HTMLElement();
        button.dataset.name = 'Escort';
        for (const ship of ['Ada', 'Bea']) {
            offer(ship);
            page.handlers['loadout-take-over-open'](button);
            assert.equal(elements['loadout-take-over-ship'].options.join(), ship);
        }
        assert.equal(elements['loadout-take-over-form'].fields.name.value, 'Escort');
        assert.equal(page.modals.join(), Array(2).fill('open loadout-take-over-modal').join());
    },
    async 'a report carries its sentence, or none, and closes its dialog once it is stored'() {
        const { page, elements } = open();
        const form = elements['loadout-report-form'];
        form.fields.text.value = 'left over';
        page.handlers['loadout-report-open']();
        assert.equal(form.fields.text.value, '');
        for (const [typed, sent] of [
            ['  Rude name. ', 'Rude name.'],
            ['  ', null],
        ]) {
            page.handlers['loadout-report-open']();
            form.fields.text.value = typed;
            await form.submitted({ preventDefault() {} });
            const report = page.writes.at(-1);
            assert.equal(report.method, 'POST');
            assert.equal(report.url, '/loadouts/code/R1KQ/reports');
            assert.equal(report.payload.text, sent);
            assert.equal(report.successMessage, 'Sent.');
        }
        assert.equal(page.modals.filter((it) => it === 'close loadout-report-modal').length, 2);
    },
    async 'a comparison whose answer got lost goes back'() {
        const { page, elements, choose } = open();
        const select = elements['loadout-basis'];
        select.isConnected = true;
        select.options = [{ value: 'own-1' }, { value: 'DEFAULT', defaultSelected: true }];
        page.lost = true;
        await choose('own-1');
        assert.equal(select.value, 'DEFAULT');
    },
    async 'taking over leads to the own copy'() {
        const { page, elements } = open();
        elements['loadout-take-over-ships'] = Object.assign(new HTMLTemplateElement(), {
            content: { cloneNode: () => 'Ada' },
        });
        page.handlers['loadout-take-over-open'](new HTMLElement());
        await elements['loadout-take-over-form'].submitted({ preventDefault() {} });
        assert.deepEqual(page.left, ['/hangar/ships/ada/loadouts?loadout=own']);
        assert.equal(page.modals.at(-1), 'close loadout-take-over-modal');
    },
    async 'a copy that arrives after its dialog closed is told and leaves the page alone'() {
        const { page, elements } = open();
        elements['loadout-take-over-ships'] = Object.assign(new HTMLTemplateElement(), {
            content: { cloneNode: () => 'Ada' },
        });
        page.handlers['loadout-take-over-open'](new HTMLElement());
        const taken = elements['loadout-take-over-form'].submitted({ preventDefault() {} });
        page.handlers['loadout-report-open']();
        await taken;
        assert.deepEqual(page.left, []);
        assert.deepEqual(page.successes, ['Taken.']);
        assert.equal(page.modals.at(-1), 'open loadout-report-modal');
    },
    async 'a copy that arrives after its dialog was opened again leaves that one open'() {
        const { page, elements } = open();
        elements['loadout-take-over-ships'] = Object.assign(new HTMLTemplateElement(), {
            content: { cloneNode: () => 'Ada' },
        });
        page.handlers['loadout-take-over-open'](new HTMLElement());
        const taken = elements['loadout-take-over-form'].submitted({ preventDefault() {} });
        page.shownModal = null;
        page.handlers['loadout-take-over-open'](new HTMLElement());
        await taken;
        assert.deepEqual(page.left, []);
        assert.deepEqual(page.successes, ['Taken.']);
        assert.equal(page.modals.at(-1), 'open loadout-take-over-modal');
    },
    async 'a refused copy leaves its dialog open and the page alone'() {
        const { page, elements } = open();
        page.refused = true;
        elements['loadout-take-over-ships'] = Object.assign(new HTMLTemplateElement(), {
            content: { cloneNode: () => 'Ada' },
        });
        page.handlers['loadout-take-over-open'](new HTMLElement());
        await elements['loadout-take-over-form'].submitted({ preventDefault() {} });
        assert.deepEqual(page.left, []);
        assert.deepEqual(page.successes, []);
        assert.equal(page.modals.at(-1), 'open loadout-take-over-modal');
    },
    async 'a late answer leaves a report that was opened again'() {
        const { page, elements } = open();
        page.handlers['loadout-report-open']();
        const sent = elements['loadout-report-form'].submitted({ preventDefault() {} });
        page.shownModal = null;
        page.handlers['loadout-report-open']();
        await sent;
        assert.equal(page.modals.at(-1), 'open loadout-report-modal');
    },
    async 'a refused report leaves its dialog open and says why'() {
        const { page, elements } = open();
        page.refused = true;
        elements['loadout-report-form'].fields.text.value = 'Again';
        await elements['loadout-report-form'].submitted({ preventDefault() {} });
        assert.equal(page.writes[0].onConflict({ detail: 'Already reported.' }), true);
        assert.equal(page.errors.join(), 'Already reported.');
        assert.equal(page.modals.length, 0);
    },
};
let failures = 0;
for (const [name, run] of Object.entries(cases)) {
    try {
        await run();
        console.log(`ok - ${name}`);
    } catch (e) {
        failures += 1;
        console.error(`not ok - ${name}\n${e.stack}`);
    }
}
if (failures > 0) {
    console.error(`${failures} failed`);
    process.exit(1);
}
