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
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { armUnsavedChanges, resetUnsavedChanges } from '/js/kernel/unsaved-changes.js';
import { followTypedQualities } from '/js/loadout/ship-loadout-typed.js';

/** The queue every request that replaces or saves the unsaved state runs in. */
const QUEUE = 'loadout-draft';
/** What the server compares with when it renders the whole editor: the default loadout. */
const PRESET_BASIS = 'DEFAULT';
/** The problem code of a write made on a state another page changed. */
export const STALE_WRITE = 'OPTIMISTIC_LOCK';

/**
 * @typedef {{ kind: string, slots?: string[], itemId?: string | null, assignment?: string | null,
 *     acquisition?: string, blueprintGuid?: string | null, position?: object,
 *     quality?: number | null }} DraftEdit
 */
/**
 * @typedef {{ place: string, trigger: string, assignment: string, id: string }} FocusKey
 */

/**
 * @typedef {object} DraftPage
 * @property {HTMLElement} editor the container the editor renders into
 * @property {string} pageUrl the page's address without a query
 * @property {KrtPageSections} sections the page's section seam
 * @property {(name: string) => string} text reads a text the page carries for its script
 * @property {() => void} focusShown puts the focus on the name of the loadout on view
 * @property {() => HTMLFormElement | null} unsavedNote finds a note that is not saved
 */

/**
 * @typedef {object} LoadoutDraft
 * @property {() => boolean} holdsChanges whether something is not saved, edits under way included
 * @property {() => boolean} underWay whether an edit is not answered yet
 * @property {() => Promise<void>} settled waits until every edit is answered
 * @property {() => object[]} entries what the slots hold, saved or not
 * @property {() => object[]} assignments who fires the assigned mounts, saved or not
 * @property {(edit: DraftEdit) => Promise<boolean>} edit makes one edit; false without an answer
 * @property {(opts?: KrtSectionRefreshOpts) => Promise<boolean>} refresh renders the editor anew and
 *     keeps what is not saved; answers whether the editor was rendered
 * @property {(load: () => Promise<boolean>) => Promise<boolean>} replace loads another loadout into
 *     the editor, which takes no input meanwhile; for a caller that asked about unsaved changes
 * @property {(load: () => Promise<boolean>) => Promise<boolean>} follow does what `replace` does once
 *     every edit is answered, or renders the editor anew when something is not saved then
 * @property {() => void} guard makes leaving the page ask first exactly while something is not
 *     saved; for a caller whose form submit cleared that
 * @property {() => string} loadoutUrl the address of the loadout on view
 * @property {() => string} loadoutId the loadout on view, empty while it cannot be edited
 * @property {() => number} equipmentVersion the counter of slots and paint last read
 * @property {() => Promise<void>} rerender renders the slots and values anew from the state here
 */

/**
 * Wires the edits of the slot table and the save bar.
 *
 * @param {DraftPage} page the page
 * @returns {LoadoutDraft} what the other parts of the page use
 */
export function createLoadoutDraft(page) {
    const { editor, sections } = page;

    /** What the values are compared with, kept while the page is open; empty for nothing. */
    let basis = PRESET_BASIS;
    /** Whether {@link refresh} is under way, which renders the unsaved state itself. */
    let refreshing = false;
    /** How many tasks hold unsaved work that the save bar does not show yet. */
    let carried = 0;
    /** How many tasks load another loadout or wait to do so. */
    let loading = 0;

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
        return carried > 0 || showsChanges();
    }

    /** @returns {boolean} whether rendering another loadout would lose something */
    function holdsWork() {
        return holdsChanges() || typed.any() || !!page.unsavedNote();
    }

    /** @returns {string} the loadout on view */
    function loadoutId() {
        return bar()?.dataset.loadoutId || '';
    }

    /** @returns {string} the address of the loadout on view */
    function loadoutUrl() {
        return `${page.pageUrl}/${encodeURIComponent(loadoutId())}`;
    }

    /** Makes leaving the page ask first exactly while something is not saved. */
    function guard() {
        const form = holdsChanges() || typed.any() ? bar() : page.unsavedNote();
        if (form) armUnsavedChanges(form);
        else resetUnsavedChanges();
    }

    /**
     * Runs a task with unsaved work the save bar does not show until the task is done.
     *
     * @template T
     * @param {() => Promise<T>} task the task
     * @returns {Promise<T>} its outcome
     */
    async function carry(task) {
        carried += 1;
        guard();
        try {
            return await task();
        } finally {
            carried -= 1;
            guard();
        }
    }

    /** Tells that the loadout an edit was made on is no longer on view. */
    function tellGone() {
        showFrontendErrorToast(page.text('conflict'));
    }

    /**
     * Shows the answer to an edit and keeps what was open and focused. The answer says which basis
     * the server took, unless another one was chosen since it was asked.
     *
     * @param {any} html the rendered workspace
     * @param {string} asked the basis the request named
     */
    function place(html, asked) {
        const workspace = document.getElementById('loadout-workspace');
        if (!workspace || typeof html !== 'string') return;
        const open = openDisclosures(workspace);
        const focused = focusKey(workspace);
        krtFetch.setTrustedHtml(workspace, html);
        const compared = document.getElementById('loadout-basis');
        if (compared instanceof HTMLSelectElement && basis === asked) basis = compared.value;
        reopen(workspace, open);
        document.dispatchEvent(
            new CustomEvent('krt:swapped', { detail: { container: workspace } }),
        );
        guard();
        if (focused && !focusAgain(focused)) page.focusShown();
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
        const before = loadoutId();
        const result = await sections.write({
            method: 'POST',
            url: loadoutUrl() + path,
            payload: { draft, edit, basis: asked || null },
            accept: 'text/html',
            toast: false,
            errorMessage: page.text('loadError'),
            onSuccess: (html) => (loadoutId() === before ? place(html, asked) : tellGone()),
        });
        return result.ok;
    }

    /**
     * Renders the workspace from the state that stands when its turn in the queue comes.
     *
     * @param {string} path the endpoint below the loadout
     */
    async function render(path) {
        await krtFetch.serialize(QUEUE, () => send(path, state(), null));
    }

    /**
     * Makes one edit of the loadout on view.
     *
     * @param {DraftEdit} edit the edit
     * @returns {Promise<boolean>} false when no answer came, so the edit can be made again
     */
    function makeEdit(edit) {
        const edited = loadoutId();
        return carry(() =>
            krtFetch.serialize(QUEUE, async () => {
                if (loadoutId() === edited) return send('/draft', state(), edit);
                tellGone();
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
        const putBack = typed.take(field);
        const answered = await makeEdit({
            kind: 'QUALITY',
            slots: slotsOf(field),
            blueprintGuid: field.dataset.blueprint,
            position: JSON.parse(field.dataset.position || 'null'),
            quality: field.value === '' ? null : Number(field.value),
        });
        if (!answered) putBack();
    }

    const typed = followTypedQualities({ editor, loadoutId, offer: setQuality, changed: guard });

    /** Waits until every edit is answered. */
    async function settled() {
        do await krtFetch.serialize(QUEUE, async () => {});
        while (carried > 0);
    }

    /**
     * Renders the editor anew and puts the unsaved state back, edits under way included.
     *
     * @param {KrtSectionRefreshOpts} [opts] `broadcast: false` tells no other page
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    function refresh(opts) {
        return krtFetch.serialize(QUEUE, () => refreshNow(opts));
    }

    /**
     * Does what {@link refresh} promises, for a task that holds the queue. Work on a loadout that is
     * gone cannot be kept, which is told.
     *
     * @param {KrtSectionRefreshOpts} [opts] `broadcast: false` tells no other page
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    async function refreshNow(opts) {
        const before = loadoutId();
        const worked = holdsWork();
        const kept = showsChanges() ? bar() : null;
        const shown = await (kept ? carry(() => refreshAround(kept, opts)) : renderAnew(opts));
        guard();
        if (worked && loadoutId() !== before) tellGone();
        return shown;
    }

    /**
     * Renders the editor anew with the chosen comparison.
     *
     * @param {KrtSectionRefreshOpts} [opts] `broadcast: false` tells no other page
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    async function renderAnew(opts) {
        const shown = await renderStored(opts);
        if (shown && comparesOtherwise()) await send('/draft', state(), null);
        return shown;
    }

    /**
     * Renders the editor from what is stored.
     *
     * @param {KrtSectionRefreshOpts} [opts] `broadcast: false` tells no other page
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    async function renderStored(opts) {
        refreshing = true;
        const [shown] = await sections.refresh('loadouts', opts).finally(() => {
            refreshing = false;
        });
        return shown;
    }

    /**
     * Renders the editor anew and puts the unsaved state back. When the server does not answer to
     * it, the save bar that holds the state returns, so the next edit or save still carries it.
     *
     * @param {HTMLFormElement} kept the save bar with the unsaved state
     * @param {KrtSectionRefreshOpts} [opts] `broadcast: false` tells no other page
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    async function refreshAround(kept, opts) {
        const before = loadoutId();
        const shown = await renderStored(opts);
        if (!shown) return false;
        if (loadoutId() !== before) {
            if (comparesOtherwise()) await send('/draft', state(), null);
        } else if (!(await send('/draft', JSON.parse(kept.dataset.state || 'null'), null))) {
            bar()?.replaceWith(kept);
        }
        return true;
    }

    /**
     * Runs a task that loads another loadout; the editor takes no input until it is done.
     *
     * @param {() => Promise<boolean>} task the task
     * @returns {Promise<boolean>} its outcome
     */
    async function closed(task) {
        loading += 1;
        editor.inert = true;
        try {
            return await task();
        } finally {
            loading -= 1;
            editor.inert = loading > 0;
            guard();
        }
    }

    /**
     * Loads another loadout into the editor, which takes no input from now on.
     *
     * @param {() => Promise<boolean>} load loads it
     * @returns {Promise<boolean>} whether it is shown
     */
    function replace(load) {
        return closed(() => krtFetch.serialize(QUEUE, load));
    }

    /**
     * Loads another loadout once every edit before is answered, or renders the editor anew when
     * something is not saved then.
     *
     * @param {() => Promise<boolean>} load loads it
     * @returns {Promise<boolean>} whether the editor was rendered
     */
    function follow(load) {
        return krtFetch.serialize(QUEUE, () => (holdsWork() ? refreshNow() : closed(load)));
    }

    /** @returns {boolean} whether a new rendering of the whole editor lacks the chosen comparison */
    function comparesOtherwise() {
        return basis !== PRESET_BASIS && !!bar();
    }

    /** Renders the slots and values anew from the state here. */
    function rerender() {
        return render('/draft');
    }

    /** Drops what is not saved, edits under way included, and shows the stored loadout. */
    async function drop() {
        typed.clear();
        const [shown] = await krtFetch.serialize(QUEUE, () =>
            sections.refresh('loadouts', { broadcast: false }),
        );
        guard();
        if (shown) page.focusShown();
    }

    /**
     * Names what another page saved and offers the two ways on. It runs inside the refused save, so
     * it does not queue behind it.
     */
    async function showConflict() {
        await sections.write({
            method: 'POST',
            url: () => `${loadoutUrl()}/draft/conflict`,
            payload: state,
            accept: 'text/html',
            toast: false,
            errorMessage: page.text('conflict'),
            onSuccess(html) {
                const notice = document.getElementById('loadout-conflict');
                krtFetch.setTrustedHtml(notice, html);
                notice?.scrollIntoView({ block: 'nearest' });
            },
        });
    }

    /**
     * Saves everything the loadout sets.
     *
     * @param {HTMLElement | null} submitter the save button
     */
    async function save(submitter) {
        const result = await sections.write({
            method: 'PUT',
            url: () => `${loadoutUrl()}/equipment`,
            payload: () => {
                const draft = state();
                return { equipmentVersion: draft.equipmentVersion, ...draft.current };
            },
            serialize: QUEUE,
            submitter,
            successMessage: page.text('saved'),
            refresh: 'loadouts',
            async onConflict(body) {
                if (body?.code !== STALE_WRITE) return false;
                await showConflict();
                return true;
            },
        });
        guard();
        if (result.ok) page.focusShown();
    }

    editor.addEventListener('submit', (event) => {
        if (event.target !== bar()) return;
        event.preventDefault();
        void save(event.submitter);
    });

    editor.addEventListener('change', (event) => {
        const select = event.target;
        if (!(select instanceof HTMLSelectElement)) return;
        if (select.id === 'loadout-paint-select') {
            void makeEdit({ kind: 'PAINT', itemId: select.value || null });
        } else if (select.id === 'loadout-basis') {
            basis = select.value;
            void rerender();
        }
    });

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
        return makeEdit({
            kind: 'ACQUIRE',
            slots: slotsOf(select),
            itemId: select.dataset.itemId,
            acquisition: select.value,
        });
    });
    krtEvents.on('change', 'loadout-blueprint', (select) => {
        if (!(select instanceof HTMLSelectElement)) return undefined;
        return makeEdit({
            kind: 'BLUEPRINT',
            slots: slotsOf(select),
            blueprintGuid: select.value || null,
        });
    });
    krtEvents.on('change', 'loadout-quality', (field) =>
        field instanceof HTMLInputElement ? setQuality(field) : undefined,
    );
    krtEvents.on('click', 'loadout-draft-rebase', () => render('/draft/rebase'));
    krtEvents.on('click', 'loadout-draft-drop', drop);

    return {
        holdsChanges,
        underWay: () => carried > 0,
        settled,
        entries: () => state()?.current.entries || [],
        assignments: () => state()?.current.assignments || [],
        edit: makeEdit,
        refresh,
        replace,
        follow,
        guard,
        loadoutUrl,
        loadoutId,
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

/**
 * Lists the open disclosures. The server gives a slot, a run and the values of a part an id that
 * outlives a new rendering.
 *
 * @param {Element} workspace the slots and values
 * @returns {Set<string>} their ids
 */
function openDisclosures(workspace) {
    return new Set(
        Array.from(workspace.querySelectorAll('details[open]'), (details) => details.id),
    );
}

/**
 * Opens the disclosures that were open, and the run an open slot is in.
 *
 * @param {Element} workspace the slots and values
 * @param {Set<string>} open the ids of those that were open
 */
function reopen(workspace, open) {
    workspace.querySelectorAll('details').forEach((details) => {
        if (!open.has(details.id)) return;
        details.open = true;
        const run = details.parentElement?.closest('details');
        if (run) run.open = true;
    });
}

/**
 * Remembers which control has the focus.
 *
 * @param {Element} workspace the slots and values
 * @returns {FocusKey | null} the control, or null when the focus is elsewhere
 */
function focusKey(workspace) {
    const active = document.activeElement;
    if (!(active instanceof HTMLElement) || !workspace.contains(active)) return null;
    const place = active.closest('details');
    return {
        place: place?.id || '',
        trigger: active.dataset.trigger || '',
        assignment: active.dataset.assignment || '',
        id: active.id,
    };
}

/**
 * Focuses the control that had the focus, or its disclosure when the control is gone or disabled.
 *
 * @param {FocusKey} key the control
 * @returns {boolean} whether something has the focus
 */
function focusAgain(key) {
    const same = key.id ? document.getElementById(key.id) : null;
    if (same) {
        same.focus({ preventScroll: true });

        return true;
    }
    const place = document.getElementById(key.place);
    const control = Array.from(place?.querySelectorAll('button[data-trigger]') || []).find(
        (button) =>
            button instanceof HTMLButtonElement &&
            !button.disabled &&
            button.dataset.trigger === key.trigger &&
            (button.dataset.assignment || '') === key.assignment,
    );
    const target = control || place?.querySelector('summary');
    if (!(target instanceof HTMLElement)) return false;
    target.focus({ preventScroll: true });
    return true;
}
