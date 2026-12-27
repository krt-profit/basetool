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
 * Tests of where a dialog opens (REQ-UI-013): one that only asks on its cancel button, one that is
 * filled in on its first field. The static ones hold the templates and scripts to it.
 */

import assert from 'node:assert/strict';
import { globSync, readFileSync } from 'node:fs';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import { BrowserPage } from './browser-page.mjs';
import { flattenModule } from './flatten-module.mjs';

const RESOURCES = fileURLToPath(new URL('../src/main/resources/', import.meta.url));

const CANCEL = '<button type="button" class="btn btn-ghost" id="cancel">Abbrechen</button>';
const SAFE_CANCEL =
    '<button type="button" class="btn btn-ghost" id="cancel" autofocus>Abbrechen</button>';
const DELETE = '<button type="submit" class="btn btn-danger" id="act">Löschen</button>';
const SAVE = '<button type="submit" class="btn btn--cta" id="act">Speichern</button>';

/** Opens a page whose button opens a dialog with a body and a foot, and counts its submits. */
function openPage(body, foot) {
    const page = new BrowserPage({
        url: 'http://localhost/',
        markup: `
            <main><button type="button" id="opener">Öffnen</button></main>
            <dialog class="krt-modal-overlay is-hidden" id="dialog">
                <div class="krt-modal" id="frame"><form id="form">
                    <div class="krt-modal-body"><p>Wirklich?</p>${body}</div>
                    <div class="krt-modal-foot">${foot}</div>
                </form></div>
            </dialog>`,
    });
    page.run(flattenModule('kernel/krt-modal.js'));
    const { document, window } = page;
    const byId = (id) => document.getElementById(id);
    let submits = 0;
    byId('form').addEventListener('submit', (event) => {
        event.preventDefault();
        submits += 1;
    });
    let openings = 0;
    byId('opener').addEventListener('click', () => {
        openings += 1;
        window.krtModal.open('dialog');
    });
    byId('cancel').addEventListener('click', () => window.krtModal.close('dialog'));
    return {
        page,
        byId,
        openings: () => openings,
        submits: () => submits,
        isOpen: () => window.krtModal.isOpen('dialog'),
    };
}

for (const [what, body, foot, expected] of [
    ['asks without a field', '', CANCEL + SAVE, 'cancel'],
    ['deletes without a field', '', CANCEL + DELETE, 'cancel'],
    ['deletes and takes a note', '<input id="field">', CANCEL + DELETE, 'cancel'],
    [
        'deletes with a preset value',
        '<input id="field" value="30" required>',
        CANCEL + DELETE,
        'cancel',
    ],
    ['deletes once its reason is given', '<input id="field" required>', CANCEL + DELETE, 'field'],
    [
        'deletes and has a required field that is off',
        '<input id="field"><input required disabled>',
        CANCEL + DELETE,
        'cancel',
    ],
    ['is filled in', '<input id="field" value="Alt">', CANCEL + SAVE, 'field'],
    ['hides its fields', '<div hidden><input id="field"></div>', CANCEL + SAVE, 'cancel'],
    ['only closes', '', CANCEL, 'frame'],
    ['names its first button', '<input id="field">', SAFE_CANCEL + SAVE, 'cancel'],
    ['deletes and names its field', '<input id="field" autofocus>', CANCEL + DELETE, 'field'],
]) {
    test(`a dialog that ${what} opens on its ${expected}`, async () => {
        const it = openPage(body, foot);
        await it.page.click(it.byId('opener'));
        assert.equal(it.page.active?.id, expected);
    });
}

for (const [what, body] of [
    ['a question', ''],
    ['a deletion with a preset value', '<input id="field" value="30" required>'],
]) {
    test(`two presses of Enter do not confirm ${what}`, async () => {
        const it = openPage(body, CANCEL + DELETE);
        await it.page.tabTo(it.byId('opener'));
        await it.page.enter();
        await it.page.enter();
        assert.equal(it.submits(), 0);
        assert.equal(it.isOpen(), false);
        assert.equal(it.page.active, it.byId('opener'));
    });
}

for (const repeats of [5, 6]) {
    test(`an Enter held for ${repeats} repeats opens a dialog once and leaves it open`, async () => {
        const it = openPage('', CANCEL + DELETE);
        await it.page.tabTo(it.byId('opener'));
        await it.page.enter();
        for (let press = 0; press < repeats; press += 1) await it.page.enter(true);
        assert.equal(it.openings(), 1);
        assert.ok(it.isOpen());
        assert.equal(it.submits(), 0);
        await it.page.enter();
        assert.equal(it.isOpen(), false);
        await it.page.enter(true);
        assert.equal(it.openings(), 1);
    });
}

test('a screen reader is told what a dialog on its cancel button asks', async () => {
    const it = openPage('', CANCEL + DELETE);
    await it.page.click(it.byId('opener'));
    const text = it.byId(it.byId('dialog').getAttribute('aria-describedby'));
    assert.match(text?.textContent ?? '', /Wirklich\?/);
});

test('a dialog that opens on its field is not described by its whole form', async () => {
    const it = openPage('<input id="field" required>', CANCEL + DELETE);
    const described = () => it.byId('dialog').hasAttribute('aria-describedby');
    await it.page.click(it.byId('opener'));
    assert.ok(!described());
    await it.page.click(it.byId('cancel'));
    it.byId('field').value = 'Grund';
    await it.page.click(it.byId('opener'));
    assert.ok(described());
    await it.page.click(it.byId('cancel'));
    it.byId('field').value = '';
    await it.page.click(it.byId('opener'));
    assert.ok(!described());
});

/** Reads the files of a directory below `src/main/resources` by their path in it. */
function filesOf(directory, pattern) {
    const files = globSync(pattern, { cwd: RESOURCES + directory });
    assert.notEqual(files.length, 0);
    return files.map((file) => [file, readFileSync(`${RESOURCES}${directory}/${file}`, 'utf8')]);
}

const TEMPLATES = filesOf('templates', '**/*.html');

/** A dialog's body and its foot. */
const PARTS = /class="krt-modal-body([\s\S]*?)<div class="krt-modal-foot[^>]*>([\s\S]*?)<\/div>/g;

/** A field, or a fragment that may hold one. */
const FIELD = /<(input(?![^>]*type="hidden")|select|textarea)\b|th:(replace|insert)=/;

test('a dialog that asks names its cancel button', () => {
    const nameless = [];
    let asking = 0;
    for (const [file, text] of TEMPLATES) {
        for (const [, body, foot] of text.matchAll(PARTS)) {
            const actions = foot.match(/<button\b/g)?.length ?? 0;
            const asks = /"btn btn-danger"/.test(foot) || (actions > 1 && !FIELD.test(body));
            if (!asks) continue;
            asking += 1;
            if (!/"btn btn-ghost[ "]|\sautofocus\b/.test(foot)) nameless.push(file);
        }
    }
    assert.ok(asking > 40, `only ${asking} asking dialogs found`);
    assert.deepEqual(nameless, []);
});

test('the first quiet button of a route dialog closes it', () => {
    const acting = [];
    let feet = 0;
    for (const [file, text] of TEMPLATES) {
        if (!file.startsWith('traderoute')) continue;
        for (const [, , foot] of text.matchAll(PARTS)) {
            const quiet = foot.match(/<button\b[^>]*"btn btn-ghost[ "][^>]*>/)?.[0];
            if (!quiet) continue;
            feet += 1;
            if (!quiet.includes('data-trigger="close-modal-display"')) acting.push(quiet);
        }
    }
    assert.ok(feet > 10, `only ${feet} route dialogs found`);
    assert.deepEqual(acting, []);
});

/** The cancel button of a foot, when the template gives it the first focus. */
const SAFE = /<button\b[^>]*btn-ghost" autofocus/;

/** Numbers a dialog may open on, because sending them unchanged changes nothing. */
const STORED = [
    'edit-finance-amount',
    'freq-value',
    'purchasing-limit-value',
    'umbuchenTargetAmount',
];

/** Whether the page or a script fills a field in before its dialog opens. */
function isPreset(tag, id, scripts) {
    if (/\s(th:field|th:value)=|\svalue="[^"]/.test(tag)) return true;
    const name = `'${RegExp.escape(id)}'`;
    const filled = "\\.value\\s*=\\s*(?!\\s|=|'')";
    const direct = new RegExp(`${name}\\)\\)?${filled}`);
    const named = new RegExp(`(\\w+)\\s*=[^;]*${name}[^;]*;[^]*?\\b\\1${filled}`);
    return scripts.some(([, text]) => direct.test(text) || named.test(text));
}

test('a dialog that opens on a preset number opens on its cancel button', () => {
    const scripts = filesOf('static/js', '**/*.js');
    const preset = [];
    const unsafe = [];
    for (const [file, text] of TEMPLATES) {
        for (const [, body, foot] of text.matchAll(PARTS)) {
            const first = body.match(
                /<(?:input(?![^>]*type="hidden")|select|textarea)\b[^>]*>/,
            )?.[0];
            if (!first?.includes('data-number-input') || !foot.includes('type="submit"')) continue;
            if (foot.includes('btn-danger')) continue;
            const id = /\s(?:th:)?id="([^"]*)"/.exec(first)?.[1];
            if (STORED.includes(id) || !isPreset(first, id, scripts)) continue;
            preset.push(id);
            if (!SAFE.test(foot)) unsafe.push(`${file}: ${id}`);
        }
    }
    assert.ok(preset.length >= 8, `only ${preset} found`);
    assert.deepEqual(unsafe, []);
});

/** Dialogs that open ready to send although no field of the template tells it. */
const READY = {
    'bank-confirm-request-modal': 1,
    'krt-p4k-apply-modal': 1,
    'order-money-repair-modal': 1,
};

for (const [id, templates] of Object.entries(READY)) {
    test(`${id} opens on its cancel button though it has fields`, () => {
        const calls = TEMPLATES.flatMap(([, text]) =>
            text
                .split(`modalId='${id}'`)
                .slice(1)
                .map((after) => after.split('krt-modal-foot')[1]),
        );
        assert.equal(calls.length, templates);
        for (const foot of calls) assert.match(foot, /^"[^<]*<button\b[^>]*btn-ghost" autofocus/);
    });
}

test('a template gives the first focus only to a button that keeps everything as it is', () => {
    const others = TEMPLATES.flatMap(([, text]) =>
        [...text.matchAll(/<button\b[^>]*\sautofocus\b[^>]*>/g)]
            .filter(([button]) => !/type="button" (id="[^"]*" )?class="btn btn-ghost"/.test(button))
            .map(([button]) => /\s(?:id|data-modal-id)="([^"]*)"/.exec(button)?.[1]),
    );
    assert.deepEqual(others.sort(), ['org-unit-changed-modal', 'unsaved-stay-btn']);
});

test('no script shows or hides a dialog past krtModal', () => {
    const ids = TEMPLATES.flatMap(([, text]) =>
        [...text.matchAll(/\bmodalId='([\w-]+)'/g)].map(([, id]) => id),
    );
    const names = [...new Set(ids)].join('|');
    assert.ok(ids.length > 140, `only ${ids.length} dialogs found`);
    const changes =
        "\\.(?:style\\b|hidden\\s*=|classList\\.(?:add|remove|toggle|replace)\\(\\s*'is-(?:open|hidden)')";
    const pattern = new RegExp(
        [
            `'(?:${names})',\\s*'(?:flex|block|grid|none)?'`,
            `'(?:${names})'\\)\\)?\\??${changes}`,
            `\\b(\\w+)\\s*=[^;=]*'(?:${names})'[^;]*;(?:(?!\\bfunction\\b)[^])*?\\b\\1\\??${changes}`,
        ].join('|'),
        'g',
    );
    const found = filesOf('static/js', '**/*.js').flatMap(([file, text]) =>
        [...text.matchAll(pattern)].map(([match]) => `${file}: ${match}`),
    );
    assert.deepEqual(found, []);
});

test('only krtModal puts a dialog into the top layer', () => {
    const callers = filesOf('static/js', '**/*.js')
        .filter(([, text]) => /\.showModal\b/.test(text))
        .map(([file]) => file.replaceAll('\\', '/'));
    assert.deepEqual(callers, ['kernel/krt-modal.js']);
});

test('no script gives the focus to a button that confirms', () => {
    const pattern =
        /\bfocus:[^}\n]*(submit|confirm|primary)|(submit|confirm|primary)(\w*|[^)\n]*\))\??\.focus\(/gi;
    const found = filesOf('static/js', '**/*.js').flatMap(([file, text]) =>
        [...text.matchAll(pattern)].map(([match]) => `${file}: ${match}`),
    );
    assert.deepEqual(found, []);
});
