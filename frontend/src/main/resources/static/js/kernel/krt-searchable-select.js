/* exported krtSearchableSelect */

import { krtComboboxRemoteSources } from '/js/kernel/krt-combobox-sources.js';
import { krtI18nText } from '/js/kernel/krt-i18n.js';
import { freeBand } from '/js/kernel/krt-free-band.js';

/**
 * Per-option metadata: camelCased `data-*` keys mapped to their values.
 *
 * @typedef {Record<string, string | undefined>} ComboboxData
 */

/**
 * A combobox option model.
 *
 * @typedef {object} ComboboxItem
 * @property {string} value the option value
 * @property {string} label the visible label
 * @property {string} search the lower-cased search haystack
 * @property {ComboboxData | undefined} data the metadata mirrored while selected
 */

let comboboxSeq = 0;

const COMBOBOX_DATA_KEYS = [
    'krtCombobox',
    'krtComboboxDone',
    'comboboxNoResults',
    'comboboxHint',
    'comboboxInvalid',
    'comboboxLoading',
    'comboboxPlaceholder',
    'comboboxMax',
    'testid',
    'search',
];

/**
 * Locates the <label> of a control, first via `for="<id>"`, then as the first label inside
 * the same .form-group, and gives it an id for aria-labelledby when it has none.
 *
 * @param {HTMLElement} select the control whose label is wanted
 * @param {string} uid the instance id used to mint a label id when missing
 * @returns {HTMLElement|null} the label element (with an id), or null
 */
function findLabel(select, uid) {
    /** @type {HTMLElement | null} */
    let label = null;
    if (select.id) {
        label = document.querySelector(`label[for="${select.id}"]`);
    }
    if (!label) {
        const group = select.closest('.form-group');
        if (group) {
            label = group.querySelector('label');
        }
    }
    if (label && !label.id) {
        label.id = `${uid}-label`;
    }
    return label && label.id ? label : null;
}

/**
 * Appends an option label to a list element, wrapping the first
 * case-insensitive occurrence of the query in a <mark> for emphasis. Built
 * from text nodes so the (backend-supplied) label is never parsed as HTML.
 *
 * @param {HTMLElement} el the list item to fill
 * @param {string} label the full option label
 * @param {string} query the lower-cased filter text (may be empty)
 */
function appendHighlighted(el, label, query) {
    const span = document.createElement('span');
    span.className = 'krt-combobox__label';
    el.appendChild(span);
    const at = query ? label.toLowerCase().indexOf(query) : -1;
    if (at < 0) {
        span.appendChild(document.createTextNode(label));
        return;
    }
    span.appendChild(document.createTextNode(label.slice(0, at)));
    const mark = document.createElement('mark');
    mark.textContent = label.slice(at, at + query.length);
    span.appendChild(mark);
    span.appendChild(document.createTextNode(label.slice(at + query.length)));
}

/**
 * Builds a combobox option model whose lower-cased `search` haystack combines the label with
 * optional extra terms (e.g. a login name from `data-search`); highlighting uses the label only.
 *
 * @param {string} value the option value (submitted via the hidden input)
 * @param {string} label the visible option label
 * @param {string} [extra] optional extra search terms not shown in the label
 * @param {ComboboxData} [data] optional per-option metadata (camelCased dataset keys) mirrored
 *     onto the hidden input while this option is selected (REQ-FE-016)
 * @returns {ComboboxItem} the option model
 */
function makeItem(value, label, extra, data) {
    const terms = extra && extra.trim() ? `${label} ${extra.trim()}` : label;
    return { value, label, search: terms.toLowerCase(), data };
}

/**
 * Collects an option's data-* attributes outside the combobox-owned keys into a plain map,
 * later mirrored onto the hidden input while the option is selected (REQ-FE-016).
 *
 * @param {HTMLOptionElement} option the source option
 * @returns {ComboboxData | undefined} the metadata map, or undefined when the option carries none
 */
function optionData(option) {
    /** @type {ComboboxData | undefined} */
    let map;
    Object.keys(option.dataset).forEach((key) => {
        if (COMBOBOX_DATA_KEYS.indexOf(key) !== -1) {
            return;
        }
        if (!map) {
            map = {};
        }
        map[key] = option.dataset[key];
    });
    return map;
}

/**
 * Enhances a native <select> in place into a searchable combobox; a no-op on a non-select or
 * an already-enhanced one.
 *
 * @param {HTMLSelectElement} select the select to upgrade
 * @param {KrtComboboxConfig} [config] optional overrides, each text key with a `data-combobox-*`
 *     fallback: `placeholder`, `noResultsText`, `hintText` (shown when capped),
 *     `invalidText` (custom validity for unmatched text), `loadingText`, `failedText`
 *     (without an attribute, for a search that failed), `maxResults` (default 50) and
 *     `remoteSource`, a `(query) => Promise<Array<{value,label,data?}>>` that fetches options on
 *     demand (debounced) instead of filtering the static list
 */
function krtSearchableSelect(select, config) {
    if (!select || select.tagName !== 'SELECT') {
        return;
    }
    if (select.dataset.krtComboboxDone === 'true') {
        return;
    }
    select.dataset.krtComboboxDone = 'true';

    const opts = config || {};
    const data = select.dataset;
    const texts = {
        noResults:
            opts.noResultsText ||
            data.comboboxNoResults ||
            krtI18nText((window.krtComboboxI18n || {}).noResults, 'krtComboboxI18n.noResults'),
        hint: opts.hintText || data.comboboxHint || '',
        invalid: opts.invalidText || data.comboboxInvalid || '',
        loading:
            opts.loadingText ||
            data.comboboxLoading ||
            (window.krtComboboxI18n || {}).loading ||
            '',
        failed: opts.failedText || (window.krtComboboxI18n || {}).failed || '',
    };
    const remoteSource = typeof opts.remoteSource === 'function' ? opts.remoteSource : null;
    const maxResults = Math.max(
        1,
        parseInt(String(opts.maxResults || data.comboboxMax || '50'), 10) || 50,
    );

    /** @type {ComboboxItem[]} */
    let items = [];
    let placeholder = opts.placeholder || data.comboboxPlaceholder || '';
    let optional = false;
    let clearLabel = '';
    Array.prototype.forEach.call(select.options, (option) => {
        if (option.value === '') {
            const emptyText = option.textContent.trim();
            if (!placeholder) {
                placeholder = emptyText;
            }
            if (!select.required) {
                optional = true;
                clearLabel = emptyText;
            }
            return;
        }
        items.push(
            makeItem(
                option.value,
                option.textContent.trim(),
                option.dataset.search,
                optionData(option),
            ),
        );
    });

    const uid = `krt-cb-${++comboboxSeq}`;
    const listboxId = `${uid}-list`;

    const wrapper = document.createElement('div');
    wrapper.className = 'krt-combobox';

    const hidden = document.createElement('input');
    hidden.type = 'hidden';
    if (select.name) {
        hidden.name = select.name;
    }
    if (select.id) {
        hidden.id = select.id;
    }
    /** @type {string[]} */
    const reservedKeys = [];
    Object.keys(data).forEach((key) => {
        if (COMBOBOX_DATA_KEYS.indexOf(key) === -1) {
            hidden.dataset[key] = data[key];
            reservedKeys.push(key);
        }
    });

    const input = document.createElement('input');
    input.type = 'text';
    input.id = `${uid}-input`;
    input.className = 'krt-combobox__input';
    input.setAttribute('role', 'combobox');
    input.setAttribute('aria-autocomplete', 'list');
    input.setAttribute('aria-expanded', 'false');
    input.setAttribute('aria-controls', listboxId);
    input.setAttribute('autocomplete', 'off');
    input.setAttribute('autocapitalize', 'none');
    input.setAttribute('spellcheck', 'false');
    if (placeholder) {
        input.placeholder = placeholder;
    }
    if (select.required) {
        input.required = true;
    }
    if (select.disabled) {
        input.disabled = true;
        hidden.disabled = true;
    }
    if (data.testid) {
        input.dataset.testid = data.testid;
    }
    const labelEl = findLabel(select, uid);
    if (labelEl) {
        input.setAttribute('aria-labelledby', labelEl.id);
        /** @type {HTMLLabelElement} */ (labelEl).htmlFor = input.id;
    }

    const listbox = document.createElement('ul');
    listbox.id = listboxId;
    listbox.className = 'krt-combobox__listbox';
    listbox.setAttribute('role', 'listbox');
    listbox.hidden = true;

    wrapper.appendChild(hidden);
    wrapper.appendChild(input);
    wrapper.appendChild(listbox);

    /** @type {string[]} */
    let mirroredKeys = [];

    /**
     * Replaces the metadata mirrored onto the hidden input with the item's own.
     *
     * @param {ComboboxItem | null} item the selected item, or null to clear
     */
    function mirrorItemData(item) {
        mirroredKeys.forEach((key) => {
            delete hidden.dataset[key];
        });
        mirroredKeys = [];
        const map = item && item.data ? item.data : null;
        if (!map) {
            return;
        }
        Object.keys(map).forEach((key) => {
            if (
                COMBOBOX_DATA_KEYS.indexOf(key) !== -1 ||
                reservedKeys.indexOf(key) !== -1 ||
                map[key] == null
            ) {
                return;
            }
            hidden.dataset[key] = map[key];
            mirroredKeys.push(key);
        });
    }

    let committedLabel = '';
    let committedValue = '';
    /** @type {any} */
    let committedItem = null;
    const preselected = items.find((it) => {
        return it.value === select.value;
    });
    if (preselected) {
        committedLabel = preselected.label;
        committedValue = preselected.value;
        committedItem = preselected;
        hidden.value = preselected.value;
        input.value = committedLabel;
        mirrorItemData(preselected);
    }

    /** @type {Node} */ (select.parentNode).replaceChild(wrapper, select);

    /** @type {{item: ComboboxItem, el: HTMLLIElement}[]} */
    let rendered = [];
    let activeIndex = -1;
    let remoteSeq = 0;
    /** @type {number | null} */
    let remoteTimer = null;
    /** @type {(() => void) | null} */
    let repositionHandler = null;

    function isOpen() {
        return listbox.hidden === false;
    }

    function positionListbox() {
        const rect = input.getBoundingClientRect();
        const band = freeBand(input);
        const gap = 4;
        const cap = 288;
        const below = band.bottom - rect.bottom;
        const above = rect.top - band.top;
        const flipUp = below < Math.min(cap, listbox.scrollHeight) && above > below;
        listbox.classList.toggle('krt-combobox__listbox--above', flipUp);
        listbox.style.position = 'fixed';
        listbox.style.left = `${rect.left}px`;
        listbox.style.right = 'auto';
        listbox.style.width = `${rect.width}px`;
        const avail = Math.max(0, Math.min(cap, (flipUp ? above : below) - gap));
        listbox.style.maxHeight = `${avail}px`;
        if (flipUp) {
            listbox.style.top = 'auto';
            listbox.style.bottom = `${window.innerHeight - rect.top}px`;
        } else {
            listbox.style.bottom = 'auto';
            listbox.style.top = `${rect.bottom}px`;
        }
    }

    function resetListboxPosition() {
        listbox.classList.remove('krt-combobox__listbox--above');
        listbox.style.position = '';
        listbox.style.left = '';
        listbox.style.right = '';
        listbox.style.top = '';
        listbox.style.bottom = '';
        listbox.style.width = '';
        listbox.style.maxHeight = '';
    }

    function attachReposition() {
        if (repositionHandler) {
            return;
        }
        repositionHandler = function () {
            if (isOpen()) {
                positionListbox();
            }
        };
        window.addEventListener('scroll', repositionHandler, true);
        window.addEventListener('resize', repositionHandler);
    }

    function detachReposition() {
        if (!repositionHandler) {
            return;
        }
        window.removeEventListener('scroll', repositionHandler, true);
        window.removeEventListener('resize', repositionHandler);
        repositionHandler = null;
    }

    /**
     * Builds a disabled notice row.
     *
     * @param {string} message the notice text
     * @returns {HTMLLIElement} the row
     */
    function noticeRow(message) {
        const li = document.createElement('li');
        li.className = 'krt-combobox__notice';
        li.setAttribute('aria-disabled', 'true');
        li.textContent = message;
        return li;
    }

    /**
     * Marks the option at the index as active, or clears the active option for an index outside
     * the rendered list.
     *
     * @param {number} index the rendered option index
     */
    function setActive(index) {
        if (activeIndex >= 0 && rendered[activeIndex]) {
            rendered[activeIndex].el.classList.remove('krt-combobox__option--active');
        }
        activeIndex = index;
        if (index < 0 || !rendered[index]) {
            input.removeAttribute('aria-activedescendant');
            return;
        }
        const el = rendered[index].el;
        el.classList.add('krt-combobox__option--active');
        input.setAttribute('aria-activedescendant', el.id);
        const top = el.offsetTop;
        const bottom = top + el.offsetHeight;
        if (top < listbox.scrollTop) {
            listbox.scrollTop = top;
        } else if (bottom > listbox.scrollTop + listbox.clientHeight) {
            listbox.scrollTop = bottom - listbox.clientHeight;
        }
    }

    /**
     * Renders the options matching the query into the listbox.
     *
     * @param {string} query the filter text
     * @param {string} [none] what stands below when no option matches
     */
    function renderOptions(query, none = texts.noResults) {
        const q = (query || '').trim().toLowerCase();
        listbox.textContent = '';
        rendered = [];
        activeIndex = -1;

        const matches = remoteSource
            ? items.slice()
            : q
              ? items.filter((it) => {
                    return (it.search || it.label.toLowerCase()).indexOf(q) !== -1;
                })
              : items.slice();
        const truncated = matches.length > maxResults;

        const rows = clearLabel && !q ? [makeItem('', clearLabel)] : [];
        Array.prototype.push.apply(rows, matches.slice(0, maxResults));

        rows.forEach((it, idx) => {
            const li = document.createElement('li');
            li.id = `${listboxId}-opt-${idx}`;
            li.className = 'krt-combobox__option';
            if (it.value === '') {
                li.classList.add('krt-combobox__option--clear');
            }
            li.setAttribute('role', 'option');
            li.setAttribute('aria-selected', it.value === hidden.value ? 'true' : 'false');
            li.dataset.value = it.value;
            appendHighlighted(li, it.label, q);
            li.addEventListener('mousedown', (event) => {
                event.preventDefault();
            });
            li.addEventListener('click', () => {
                commit(it);
            });
            li.addEventListener('mousemove', () => {
                if (activeIndex !== idx) {
                    setActive(idx);
                }
            });
            listbox.appendChild(li);
            rendered.push({ item: it, el: li });
        });

        if (matches.length === 0) {
            listbox.appendChild(noticeRow(none));
        } else if (truncated && texts.hint) {
            listbox.appendChild(noticeRow(texts.hint));
        }
    }

    function highlightCommitted() {
        const selIdx = rendered.findIndex((r) => {
            return r.item.value === hidden.value;
        });
        if (selIdx >= 0) {
            setActive(selIdx);
        }
    }

    /**
     * Opens the listbox filtered by the query.
     *
     * @param {string} query the filter text
     */
    function open(query) {
        renderOptions(query);
        listbox.hidden = false;
        input.setAttribute('aria-expanded', 'true');
        positionListbox();
        attachReposition();
        highlightCommitted();
    }

    function renderLoading() {
        listbox.textContent = '';
        rendered = [];
        activeIndex = -1;
        listbox.appendChild(noticeRow(texts.loading || texts.hint || ''));
    }

    /**
     * Fetches the options for the query from the remote source and renders them, unless a later
     * query was scheduled after this one.
     *
     * @param {string} query the filter text
     * @param {number} token the sequence number {@link openRemote} gave this query
     */
    function loadRemote(query, token) {
        Promise.resolve(/** @type {KrtComboboxRemoteSource} */ (remoteSource)(query))
            .then((list) => {
                if (token !== remoteSeq || !isOpen()) {
                    return;
                }
                items = Array.isArray(list) ? list.slice() : [];
                renderOptions(query);
                positionListbox();
                highlightCommitted();
            })
            .catch(() => {
                if (token !== remoteSeq || !isOpen()) {
                    return;
                }
                items = [];
                renderOptions(query, texts.failed || texts.noResults);
                positionListbox();
            });
    }

    /**
     * Opens the listbox with a loading notice and fetches the options after the delay. The query
     * supersedes every earlier one from this call on, so an answer still in flight is dropped
     * instead of replacing the notice or the rows under the pointer (REQ-FE-016).
     *
     * @param {string} query the filter text
     * @param {number} delay the debounce in milliseconds
     */
    function openRemote(query, delay) {
        const token = ++remoteSeq;
        renderLoading();
        listbox.hidden = false;
        input.setAttribute('aria-expanded', 'true');
        positionListbox();
        attachReposition();
        window.clearTimeout(remoteTimer ?? undefined);
        remoteTimer = window.setTimeout(() => {
            loadRemote(query, token);
        }, delay || 0);
    }

    function close() {
        if (!isOpen()) {
            return;
        }
        listbox.hidden = true;
        input.setAttribute('aria-expanded', 'false');
        input.removeAttribute('aria-activedescendant');
        activeIndex = -1;
        detachReposition();
        resetListboxPosition();
    }

    /**
     * Makes an item the selection, so whoever listens to `change` finds it there.
     *
     * @param {ComboboxItem | null} item the item, or null for none; an empty value clears as well
     * @returns {boolean} whether the value or the selection moved
     */
    function take(item) {
        committedItem = item && item.value ? item : null;
        const value = committedItem ? committedItem.value : '';
        const moved = hidden.value !== value || committedValue !== value;
        hidden.value = value;
        committedValue = value;
        committedLabel = committedItem ? committedItem.label : '';
        mirrorItemData(committedItem);
        return moved;
    }

    /**
     * Commits the item as the selection and fires `change` when the selection moves.
     *
     * @param {ComboboxItem} item the chosen item; an empty value clears the selection
     */
    function commit(item) {
        const changed = take(item);
        input.value = committedLabel;
        input.setCustomValidity('');
        close();
        if (changed) {
            hidden.dispatchEvent(new Event('change', { bubbles: true }));
        }
    }

    /**
     * Restores the committed selection to the textbox, the hidden value and the mirrored option
     * metadata, and fires `change` when the hidden value moves.
     */
    function restoreCommitted() {
        const changed = hidden.value !== committedValue;
        hidden.value = committedValue;
        mirrorItemData(committedItem);
        input.value = committedLabel;
        input.setCustomValidity('');
        if (changed) {
            hidden.dispatchEvent(new Event('change', { bubbles: true }));
        }
    }

    /**
     * Follows the typed text: the full label of an option selects it and an emptied field clears the
     * selection. Any other text empties the hidden value alone and keeps the selection, which
     * `restoreCommitted` brings back.
     */
    function reconcile() {
        const typed = input.value.trim().toLowerCase();
        /** @type {any} */
        let exact = null;
        if (!opts.explicitChoice) {
            for (let i = 0; i < items.length; i++) {
                if (items[i].label.toLowerCase() === typed) {
                    exact = items[i];
                    break;
                }
            }
        }
        let changed;
        if (exact || opts.explicitChoice || (optional && !typed)) {
            changed = take(exact);
        } else {
            changed = hidden.value !== '';
            hidden.value = '';
            mirrorItemData(null);
        }
        input.setCustomValidity(typed && !exact ? texts.invalid : '');
        if (changed) {
            hidden.dispatchEvent(new Event('change', { bubbles: true }));
        }
    }

    input.addEventListener('focus', () => {
        input.select();
    });

    input.addEventListener('click', () => {
        if (isOpen()) {
            close();
        } else if (remoteSource) {
            openRemote('', 0);
        } else {
            open('');
        }
    });

    input.addEventListener('input', () => {
        if (remoteSource) {
            openRemote(input.value, 250);
        } else {
            open(input.value);
        }
        reconcile();
    });

    input.addEventListener('keydown', (event) => {
        switch (event.key) {
            case 'ArrowDown':
                event.preventDefault();
                if (!isOpen()) {
                    if (remoteSource) {
                        openRemote('', 0);
                    } else {
                        open('');
                        if (activeIndex < 0) {
                            setActive(0);
                        }
                    }
                } else {
                    setActive(activeIndex + 1 >= rendered.length ? 0 : activeIndex + 1);
                }
                break;
            case 'ArrowUp':
                event.preventDefault();
                if (!isOpen()) {
                    if (remoteSource) {
                        openRemote('', 0);
                    } else {
                        open('');
                        if (activeIndex < 0) {
                            setActive(rendered.length - 1);
                        }
                    }
                } else {
                    setActive(activeIndex - 1 < 0 ? rendered.length - 1 : activeIndex - 1);
                }
                break;
            case 'Enter':
                if (isOpen() && activeIndex >= 0 && rendered[activeIndex]) {
                    event.preventDefault();
                    commit(rendered[activeIndex].item);
                } else if (isOpen() && rendered.length === 1) {
                    event.preventDefault();
                    commit(rendered[0].item);
                } else if (isOpen()) {
                    close();
                }
                break;
            case 'Escape':
                if (isOpen()) {
                    event.preventDefault();
                    close();
                    restoreCommitted();
                }
                break;
            case 'Home':
                if (isOpen() && rendered.length) {
                    event.preventDefault();
                    setActive(0);
                }
                break;
            case 'End':
                if (isOpen() && rendered.length) {
                    event.preventDefault();
                    setActive(rendered.length - 1);
                }
                break;
            default:
                break;
        }
    });

    input.addEventListener('blur', () => {
        window.setTimeout(() => {
            if (document.activeElement === input) {
                return;
            }
            close();
            restoreCommitted();
        }, 150);
    });

    /**
     * Selects the option with the given value, syncing the hidden value and the visible label
     * without firing `change`. A value outside the loaded items is accepted only with a
     * non-blank `label`; otherwise the selection is cleared.
     *
     * @param {string} value the option value to select, or empty/unknown to clear
     * @param {string} [label] the label for a value outside the loaded items; ignored when the
     *     value resolves locally
     * @param {ComboboxData} [data] option metadata mirrored onto the hidden input (REQ-FE-016)
     */
    function setValue(value, label, data) {
        const v = value == null ? '' : String(value);
        /** @type {any} */
        let match = null;
        for (let i = 0; i < items.length; i++) {
            if (items[i].value === v) {
                match = items[i];
                break;
            }
        }
        if (!match && v && label != null && String(label).trim() !== '') {
            match = makeItem(v, String(label), undefined, data);
        }
        hidden.value = match ? match.value : '';
        mirrorItemData(match);
        committedLabel = match ? match.label : '';
        committedValue = match ? match.value : '';
        committedItem = match;
        input.value = committedLabel;
        input.setCustomValidity('');
    }

    /**
     * Names the committed selection with its label and option metadata, so it can be restored
     * through {@link setValue} without a lookup.
     *
     * @returns {KrtComboboxSelection} the committed selection; an empty value when none is made
     */
    function selection() {
        /** @type {Record<string, string>} */
        const data = {};
        const map = committedItem && committedItem.data ? committedItem.data : {};
        Object.keys(map).forEach((key) => {
            if (map[key] != null) {
                data[key] = String(map[key]);
            }
        });
        return { value: committedValue, label: committedLabel, data };
    }

    const controller = { setValue, selection };
    hidden.krtCombobox = controller;
    wrapper.krtCombobox = controller;
}

/**
 * Derives the combobox configuration from the select's `data-combobox-*` attributes and the
 * page's combobox i18n dictionary.
 *
 * @param {HTMLElement} select the select carrying `data-krt-combobox`
 * @returns {KrtComboboxConfig} the configuration
 */
function autoConfig(select) {
    const i18n = window.krtComboboxI18n || {};
    const d = select.dataset;
    const remoteSources = krtComboboxRemoteSources;
    const kindKey = /** @type {string} */ (d.krtCombobox);
    const remoteSource = remoteSources[kindKey];
    /** @type {{placeholder?: string, noResults?: string, maxResults?: string | number}} */
    const kind = (i18n.kinds || {})[kindKey] || {};
    return {
        placeholder: d.comboboxPlaceholder || kind.placeholder || i18n.placeholder,
        noResultsText: d.comboboxNoResults || kind.noResults || i18n.noResults,
        maxResults: d.comboboxMax || kind.maxResults,
        hintText: d.comboboxHint || i18n.hint,
        invalidText: d.comboboxInvalid || i18n.invalid,
        loadingText: d.comboboxLoading || i18n.loading,
        remoteSource:
            typeof remoteSource === 'function'
                ? (/** @type {string} */ query) => remoteSource(query, select)
                : undefined,
    };
}

/**
 * Enhances every `select[data-krt-combobox]` below the root.
 *
 * @param {ParentNode | null | undefined} root the container to scan
 */
function enhanceWithin(root) {
    if (!root || typeof root.querySelectorAll !== 'function') {
        return;
    }
    Array.prototype.forEach.call(root.querySelectorAll('select[data-krt-combobox]'), (select) => {
        krtSearchableSelect(select, autoConfig(select));
    });
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => {
        enhanceWithin(document);
    });
} else {
    enhanceWithin(document);
}
document.addEventListener('krt:swapped', (event) => {
    const detail = /** @type {CustomEvent} */ (event).detail;
    enhanceWithin((detail && detail.container) || document);
});

export { krtSearchableSelect, enhanceWithin as krtEnhanceComboboxes };

window.krtSearchableSelect = krtSearchableSelect;
