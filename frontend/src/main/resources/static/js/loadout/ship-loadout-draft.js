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
 * The unsaved state of the loadout on view (REQ-LOADOUT-032). The page carries it as JSON on the
 * save bar and sends it with every edit; the server answers with the slots, the values and the new
 * state.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { giveFocusBack } from '/js/kernel/focus-return.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { dropWish } from '/js/kernel/last-wish.js';
import { isCovered } from '/js/kernel/own-dialog.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import {
    armUnsavedChanges,
    resetUnsavedChanges,
    watchUnsavedWork,
} from '/js/kernel/unsaved-changes.js';
import { choose } from '/js/loadout/loadout-choice.js';
import { followTypedQualities } from '/js/loadout/ship-loadout-typed.js';
import { trackWrites } from '/js/loadout/ship-loadout-writes.js';

/** The queue every request that replaces or saves the unsaved state runs in. */
const QUEUE = 'loadout-draft';
/** What the server compares with when it renders the whole editor: the default loadout. */
const PRESET_BASIS = 'DEFAULT';
/** The problem code of a write made on a state another page changed. */
export const STALE_WRITE = 'OPTIMISTIC_LOCK';
/** The status of a write on something that is gone. */
export const HTTP_NOT_FOUND = 404;

/**
 * @typedef {{ kind: string, slots?: string[], itemId?: string | null, assignment?: string | null,
 *     acquisition?: string, blueprintGuid?: string | null, position?: object,
 *     quality?: number | null }} DraftEdit
 */

/**
 * @typedef {object} DraftPage
 * @property {HTMLElement} editor the container the editor renders into
 * @property {string} pageUrl the page's address without a query
 * @property {KrtPageSections} sections the page's section seam
 * @property {(name: string) => string} text reads a text the page carries for its script
 * @property {import('/js/loadout/ship-loadout-hands.js').Hands} hands follows the renderings
 * @property {() => void} focusShown puts the focus on the name of the loadout on view
 * @property {() => string[]} noteTexts lists the notes that are not saved
 * @property {() => HTMLFormElement | null} unsavedNote finds the form of a note that is not saved
 */

/**
 * What a member typed and did not save, and the unsaved state as the page carries it, empty without a
 * change.
 *
 * @typedef {{ texts: string[], state: string }} Work
 */

/** @typedef {() => Promise<boolean[]>} RenderEditor */

/**
 * @typedef {object} LoadoutDraft
 * @property {() => boolean} holdsChanges whether something is not saved, edits under way included
 * @property {import('/js/loadout/ship-loadout-writes.js').Writes} writes the requests that hold work
 *     of the member
 * @property {() => object[]} entries what the slots hold, saved or not
 * @property {() => object[]} assignments who fires the assigned mounts, saved or not
 * @property {(edit: DraftEdit, loadoutId?: string) => Promise<boolean>} edit makes one edit of the
 *     named loadout, the one on view when left out; false without an answer
 * @property {(opts?: KrtSectionRefreshOpts | RenderEditor) => Promise<boolean>} refresh renders the
 *     editor anew and keeps what is not saved
 * @property {(load: () => Promise<boolean>) => Promise<boolean>} replace loads another loadout into
 *     the editor, which takes no input meanwhile; for a caller that asked about unsaved changes
 * @property {(load: () => Promise<boolean>) => Promise<boolean>} follow does what `replace` does once
 *     every edit is answered, or renders the editor anew when something is not saved then, or a
 *     dialog is open or about to open
 * @property {() => Promise<Work>} work what is typed now and what the edits made so far come to
 * @property {(loadoutId: string, given: Work, load: () => Promise<boolean>) => Promise<boolean>} leave
 *     does what `replace` does when a deleted loadout is on view, and renders the editor anew
 *     otherwise; tells what the member did after giving up the named work
 * @property {(text: string) => void} tellDropped tells a typed text whose field is gone, unless the
 *     member gave it up
 * @property {() => void} guard marks the form that holds unsaved work
 * @property {() => string} loadoutUrl the address of the loadout on view
 * @property {() => string} loadoutId the loadout on view, empty while it cannot be edited
 * @property {() => number} equipmentVersion the counter of slots and paint last read
 * @property {() => Promise<boolean>} rerender renders the slots and values anew from the state here
 */

/**
 * Finds the loadout on view.
 *
 * @returns {string} the loadout, empty while it cannot be edited
 */
export function loadoutOnView() {
    return document.getElementById('loadout-draft')?.dataset.loadoutId || '';
}

/**
 * Wires the edits of the slot table and the save bar.
 *
 * @param {DraftPage} page the page
 * @returns {LoadoutDraft} what the other parts of the page use
 */
export function createLoadoutDraft(page) {
    const { editor, sections, hands } = page;

    /** What the values are compared with, kept while the page is open; empty for nothing. */
    let basis = PRESET_BASIS;
    /** Whether {@link refresh} is under way, which renders the unsaved state itself. */
    let refreshing = false;
    const writes = trackWrites(hands, guard);
    /** How many tasks load another loadout or wait to do so. */
    let loading = 0;
    /** Whether the next rendering forgets what is typed. */
    let dropping = false;
    /**
     * The texts the member gave up with the loadout that goes.
     *
     * @type {string[]}
     */
    let givenUp = [];
    /** The loadout this page deleted last. */
    let deleted = '';
    /**
     * The slots and values that return after the next rendering of the same loadout.
     *
     * @type {{ loadoutId: string, workspace: Element } | null}
     */
    let kept = null;

    /** @returns {HTMLFormElement | null} the save bar, null while the loadout cannot be edited */
    function bar() {
        return /** @type {HTMLFormElement | null} */ (document.getElementById('loadout-draft'));
    }

    /** @returns {any} the unsaved state */
    function state() {
        return JSON.parse(bar()?.dataset.state || 'null');
    }

    /** @returns {boolean} whether the save bar shows something that is not saved */
    function showsChanges() {
        return Number(bar()?.dataset.changes || 0) > 0;
    }

    /** @returns {boolean} whether something is not saved, edits under way included */
    function holdsChanges() {
        return writes.any('edit') || showsChanges();
    }

    /** @returns {string[]} what is typed and not saved */
    function texts() {
        return [...typed.texts(), ...page.noteTexts()];
    }

    /** @returns {string} the unsaved state as the page carries it, empty without a change */
    function unsaved() {
        return (showsChanges() && bar()?.dataset.state) || '';
    }

    /** @returns {Promise<Work>} what is typed now and what the edits made so far come to */
    function work() {
        const present = texts();
        return krtFetch.serialize(QUEUE, async () => ({ texts: present, state: unsaved() }));
    }

    /** @returns {boolean} whether rendering another loadout would lose something */
    function holdsInput() {
        return holdsChanges() || texts().length > 0;
    }

    /** @returns {string} the address of the loadout on view */
    function loadoutUrl() {
        return `${page.pageUrl}/${encodeURIComponent(loadoutOnView())}`;
    }

    /** Marks the form that holds unsaved work, which keeps the changes of other pages waiting. */
    function guard() {
        const form = holdsChanges() || typed.texts().length > 0 ? bar() : page.unsavedNote();
        if (form) armUnsavedChanges(form);
        else resetUnsavedChanges();
    }

    /**
     * Tells that the loadout an edit was made on is no longer on view.
     *
     * @param {string} loadoutId the loadout
     */
    function tellGone(loadoutId) {
        showFrontendErrorToast(page.text(loadoutId === deleted ? 'changeLost' : 'conflict'));
    }

    /**
     * Tells a typed text whose field is gone, unless the member gave it up.
     *
     * @param {string} text the text
     */
    function tellDropped(text) {
        if (!text.trim() || givenUp.includes(text)) return;
        showFrontendErrorToast(`${page.text('inputDropped')} ${text}`);
    }

    /**
     * Shows the answer to an edit. The answer says which basis the server took, unless another one
     * was chosen since it was asked.
     *
     * @param {any} html the rendered workspace
     * @param {string} asked the basis the request named
     */
    async function place(html, asked) {
        const workspace = document.getElementById('loadout-workspace');
        if (!workspace || typeof html !== 'string') return;
        await krtFetch.place(workspace, html);
        const compared = document.getElementById('loadout-basis');
        if (compared instanceof HTMLSelectElement && basis === asked) basis = compared.value;
        guard();
    }

    /**
     * Sends an unsaved state and shows the workspace the server renders from it. Only for a task
     * that holds the queue.
     *
     * @param {string} path the endpoint below the loadout
     * @param {any} draft the unsaved state
     * @param {DraftEdit | null} edit what to change about it
     * @returns {Promise<boolean>} whether the answer is shown
     */
    async function send(path, draft, edit) {
        const asked = basis;
        const before = loadoutOnView();
        const result = await sections.write({
            method: 'POST',
            url: loadoutUrl() + path,
            payload: { draft, edit, basis: asked || null },
            submitter: false,
            accept: 'text/html',
            toast: false,
            errorMessage: page.text('loadError'),
            onSuccess: (html) =>
                loadoutOnView() === before ? place(html, asked) : tellGone(before),
        });
        return result.ok;
    }

    /**
     * Renders the workspace from the state that stands when its turn in the queue comes, if a loadout
     * can be edited then.
     *
     * @param {string} path the endpoint below the loadout
     * @returns {Promise<boolean>} whether the answer is shown
     */
    function render(path) {
        return krtFetch.serialize(QUEUE, async () => !!bar() && (await send(path, state(), null)));
    }

    /**
     * Makes one edit of a loadout, unless it is no longer on view when its turn comes.
     *
     * @param {DraftEdit} edit the edit
     * @param {string} [edited] the loadout, the one on view when left out
     * @returns {Promise<boolean>} false when no answer came, so the edit can be made again
     */
    function makeEdit(edit, edited = loadoutOnView()) {
        return writes.run('edit', () =>
            krtFetch.serialize(QUEUE, async () => {
                if (loadoutOnView() === edited) return send('/draft', state(), edit);
                // A quality typed into a loadout deleted here is told with its text.
                if (edit.kind !== 'QUALITY' || edited !== deleted) tellGone(edited);
                return true;
            }),
        );
    }

    /**
     * Sends a quality when its field accepts it, and keeps it as typed when no answer comes.
     *
     * @param {HTMLInputElement} field the field
     */
    async function setQuality(field) {
        if (!field.reportValidity()) {
            typed.refuse(field);
            return;
        }
        const settle = typed.send(field);
        settle(
            await makeEdit({
                kind: 'QUALITY',
                slots: slotsOf(field),
                blueprintGuid: field.dataset.blueprint,
                position: JSON.parse(field.dataset.position || 'null'),
                quality: field.value === '' ? null : Number(field.value),
            }),
        );
    }

    hands.onReplaced((container) => {
        if (dropping) typed.clear();
        if (container === editor && kept?.loadoutId === loadoutOnView()) {
            document.getElementById('loadout-workspace')?.replaceWith(kept.workspace);
        }
    });
    const typed = followTypedQualities({
        editor,
        hands,
        loadoutId: loadoutOnView,
        offer: setQuality,
        changed: guard,
        dropped: tellDropped,
    });
    watchUnsavedWork(() => holdsInput() || writes.any() || writes.holdsText());

    /**
     * Renders the editor anew and puts the unsaved state back, edits under way included.
     *
     * @param {KrtSectionRefreshOpts | RenderEditor} [opts] local options or the receiver's guarded swap
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    function refresh(opts) {
        return krtFetch.serialize(QUEUE, () => refreshNow(opts));
    }

    /**
     * Does what {@link refresh} promises, for a task that holds the queue. Work on a loadout that is
     * gone cannot be kept, which is told.
     *
     * @param {KrtSectionRefreshOpts | RenderEditor} [opts] local options or the receiver's guarded swap
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    async function refreshNow(opts) {
        const renderEditor =
            typeof opts === 'function' ? opts : () => sections.refresh('loadouts', opts);
        const loadoutId = loadoutOnView();
        const worked = holdsInput();
        const workspace = showsChanges() ? document.getElementById('loadout-workspace') : null;
        kept = workspace && { loadoutId, workspace };
        const shown = await (kept
            ? writes.run('edit', () => renderAnew(true, renderEditor))
            : renderAnew(false, renderEditor));
        guard();
        if (worked && loadoutOnView() !== loadoutId) tellGone(loadoutId);
        return shown;
    }

    /**
     * Renders the editor from what is stored, then the slots and values from the unsaved state and
     * the chosen comparison. The unsaved state stays on view meanwhile, and when no answer to it
     * comes.
     *
     * @param {boolean} unsaved whether there is an unsaved state
     * @param {RenderEditor} renderEditor swaps the editor when the request may still apply
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    async function renderAnew(unsaved, renderEditor) {
        const before = loadoutOnView();
        refreshing = true;
        const [shown] = await renderEditor().finally(() => {
            refreshing = false;
            kept = null;
        });
        const isKept = unsaved && loadoutOnView() === before;
        if (shown && (isKept || comparesOtherwise())) await send('/draft', state(), null);
        return shown;
    }

    /**
     * Runs a task that loads a loadout. The editor takes no input until it is done; then the focus
     * it lost goes to the name of another loadout, or back when the same one is on view.
     *
     * @param {() => Promise<boolean>} task the task
     * @returns {Promise<boolean>} its outcome
     */
    async function closed(task) {
        const focused = document.activeElement;
        const before = loadoutOnView();
        loading += 1;
        editor.inert = true;
        try {
            return await task();
        } finally {
            loading -= 1;
            editor.inert = loading > 0;
            guard();
            if (document.activeElement === document.body) {
                if (loadoutOnView() === before) giveFocusBack(focused);
                else page.focusShown();
            }
        }
    }

    /**
     * Loads another loadout into the editor, which takes no input from now on. A press that still
     * waits is taken back.
     *
     * @param {() => Promise<boolean>} load loads it
     * @returns {Promise<boolean>} whether it is shown
     */
    function replace(load) {
        dropWish();
        return closed(() => krtFetch.serialize(QUEUE, load));
    }

    /**
     * Loads another loadout once every edit before is answered, or renders the editor anew when
     * something is not saved then, or a dialog of the loadout on view is open or about to open.
     *
     * @param {() => Promise<boolean>} load loads it
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    function follow(load) {
        return krtFetch.serialize(QUEUE, () =>
            holdsInput() || isCovered() || writes.isAsked() ? refreshNow() : closed(load),
        );
    }

    /**
     * Shows another loadout in place of a deleted one, or renders the editor anew when the deleted
     * one is not on view. What the member did since giving up their work is told.
     *
     * @param {string} loadoutId the deleted loadout
     * @param {Work} given the work the member gave up
     * @param {() => Promise<boolean>} load loads the other one
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    function leave(loadoutId, given, load) {
        deleted = loadoutId;
        return krtFetch.serialize(QUEUE, async () => {
            if (loadoutOnView() !== loadoutId) return refreshNow();
            const last = unsaved();
            givenUp = given.texts;
            const shown = await closed(load).finally(() => (givenUp = []));
            if (shown && last && last !== given.state) tellGone(loadoutId);
            return shown;
        });
    }

    /** @returns {boolean} whether a new rendering of the whole editor lacks the chosen comparison */
    function comparesOtherwise() {
        return basis !== PRESET_BASIS && !!bar();
    }

    /** @returns {Promise<boolean>} whether the slots and values are rendered from the state here */
    function rerender() {
        return render('/draft');
    }

    /** Drops what is not saved, edits under way included, and shows the stored loadout. */
    async function drop() {
        await replace(async () => {
            dropping = true;
            const [shown] = await sections.refresh('loadouts', { broadcast: false }).finally(() => {
                dropping = false;
            });
            return shown;
        });
    }

    /** Names what another page saved and offers the two ways on. */
    async function showConflict() {
        await sections.write({
            method: 'POST',
            url: `${loadoutUrl()}/draft/conflict`,
            payload: state(),
            accept: 'text/html',
            toast: false,
            errorMessage: page.text('conflict'),
            async onSuccess(html) {
                const notice = document.getElementById('loadout-conflict');
                if (!notice || typeof html !== 'string') return;
                await krtFetch.place(notice, html);
                notice.scrollIntoView({ block: 'nearest' });
            },
        });
    }

    /**
     * Asks whether the server already holds everything a refused save wanted, as after a save whose
     * answer got lost.
     *
     * @returns {Promise<boolean>} true when nothing is left to save
     */
    async function isStored() {
        const { ok, body } = await sections.write({
            method: 'POST',
            url: `${loadoutUrl()}/draft/rebase`,
            payload: { draft: state(), edit: null, basis: basis || null },
            accept: 'text/html',
            toast: false,
            onError: () => true,
            onNetworkError: () => true,
        });
        if (!ok || typeof body !== 'string') return false;
        const rebased = krtFetch.parseTrustedDocument(body).getElementById('loadout-draft');
        return rebased?.dataset.changes === '0';
    }

    /** Saves everything the loadout sets, unless a save before did so. Holds the queue. */
    async function saveNow() {
        const draft = state();
        if (!showsChanges()) return;
        await sections.write({
            method: 'PUT',
            url: `${loadoutUrl()}/equipment`,
            payload: { equipmentVersion: draft.equipmentVersion, ...draft.current },
            submitter: false,
            successMessage: page.text('saved'),
            onSuccess: () => sections.refresh('loadouts'),
            async onConflict(body) {
                if (body?.code !== STALE_WRITE) return false;
                if (await isStored()) {
                    await sections.refresh('loadouts');
                    showFrontendSuccessToast(page.text('saved'));
                } else {
                    await showConflict();
                }
                return true;
            },
        });
    }

    editor.addEventListener('submit', (event) => {
        if (event.target !== bar()) return;
        event.preventDefault();
        void writes.run('stored', () => krtFetch.serialize(QUEUE, saveNow));
    });

    editor.addEventListener('change', (event) => {
        const select = event.target;
        if (!(select instanceof HTMLSelectElement)) return;
        if (select.id === 'loadout-paint-select') {
            void choose(select, () => makeEdit({ kind: 'PAINT', itemId: select.value || null }));
        } else if (select.id === 'loadout-basis') {
            void compare(select);
        }
    });

    /**
     * Compares the values with the chosen basis.
     *
     * @param {HTMLSelectElement} select the choice
     */
    async function compare(select) {
        const before = basis;
        const chosen = select.value;
        basis = chosen;
        if (!(await choose(select, rerender)) && basis === chosen) basis = before;
    }

    document.addEventListener('krt:swapped', (event) => {
        if (event.detail.container !== editor || refreshing) return;
        if (comparesOtherwise()) void rerender();
    });

    krtEvents.on('click', 'loadout-slot-empty', (button) =>
        makeEdit({ kind: 'EMPTY', slots: slotsOf(button) }),
    );
    krtEvents.on('click', 'loadout-slot-reset', (button) =>
        makeEdit({ kind: 'RESET', slots: slotsOf(button) }),
    );
    krtEvents.on('click', 'loadout-assign', (button) =>
        makeEdit({
            kind: 'ASSIGN',
            slots: slotsOf(button),
            assignment: button.dataset.assignment || null,
        }),
    );
    krtEvents.on('change', 'loadout-acquire', (select) => {
        if (!(select instanceof HTMLSelectElement)) return undefined;
        return choose(select, () =>
            makeEdit({
                kind: 'ACQUIRE',
                slots: slotsOf(select),
                itemId: select.dataset.itemId,
                acquisition: select.value,
            }),
        );
    });
    krtEvents.on('change', 'loadout-blueprint', (select) => {
        if (!(select instanceof HTMLSelectElement)) return undefined;
        return choose(select, () =>
            makeEdit({
                kind: 'BLUEPRINT',
                slots: slotsOf(select),
                blueprintGuid: select.value || null,
            }),
        );
    });
    krtEvents.on('change', 'loadout-quality', (field) =>
        field instanceof HTMLInputElement && !hands.replacing() ? setQuality(field) : undefined,
    );
    krtEvents.on('click', 'loadout-draft-rebase', () => render('/draft/rebase'));
    krtEvents.on('click', 'loadout-draft-drop', drop);

    return {
        holdsChanges,
        writes,
        entries: () => state()?.current.entries || [],
        assignments: () => state()?.current.assignments || [],
        edit: makeEdit,
        refresh,
        replace,
        follow,
        work,
        leave,
        tellDropped,
        guard,
        loadoutUrl,
        loadoutId: loadoutOnView,
        equipmentVersion: () => Number(state()?.equipmentVersion),
        rerender,
    };
}

/**
 * Names the slots a control changes: its own, or every slot of the run it stands in.
 *
 * @param {Element} control the control inside the panel of a slot or a run
 * @returns {string[]} the paths of the slots
 */
export function slotsOf(control) {
    const place = control.closest('details, [data-slot]');
    if (!place) return [];
    const own = place.getAttribute('data-slot');
    if (own !== null) return [own];
    return Array.from(
        place.querySelectorAll('details[data-slot]'),
        (slot) => slot.getAttribute('data-slot') || '',
    );
}
