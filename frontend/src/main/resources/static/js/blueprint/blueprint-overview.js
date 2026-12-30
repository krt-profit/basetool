import { safeSameOriginUrl } from '/js/kernel/safe-url.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { krtI18nText } from '/js/kernel/krt-i18n.js';

const RESULTS_ID = 'bp-overview-results';
const results = krtPageSections.create({
    topicClass: 'CATALOGUE',
    topic: 'catalogue',
    sections: { catalogue: { container: `#${RESULTS_ID}`, fragmentValue: 'results' } },
    pageUrl: () => window.location.pathname + window.location.search,
    receiver: { coalesceMs: 1500 },
});
const CHIP_LIMIT = 4;
const MAX_PARALLEL = 4;

/** @type {HTMLElement[]} */
const queue = [];
let running = 0;
/** @type {IntersectionObserver | null} */
let observer = null;

/**
 * @typedef {{ ownerName: string, orgUnitMember?: boolean }} BpoOwner
 */

function config() {
    return window.krtBlueprintOverview || {};
}

function i18n() {
    return config().i18n || {};
}

/**
 * Creates a detached element with an optional class and text content.
 *
 * @param {string} tag element tag name
 * @param {string | null} [cls] class attribute to set when truthy
 * @param {string | null} [text] text content to set when not null/undefined
 * @returns {HTMLElement} the new, unattached element
 */
function el(tag, cls, text) {
    const node = document.createElement(tag);
    if (cls) {
        node.className = cls;
    }
    if (text != null) {
        node.textContent = text;
    }
    return node;
}

/**
 * Removes every child of `node`.
 *
 * @param {Node} node the node to empty
 * @returns {void}
 */
function clear(node) {
    while (node.firstChild) {
        node.removeChild(node.firstChild);
    }
}

/**
 * Builds the same-origin owners URL of one availability row.
 *
 * @param {string} productKey the row's variant family key
 * @returns {string} the owners endpoint URL
 */
function ownersUrl(productKey) {
    const base = config().ownersUrl || '';
    const sep = base.indexOf('?') === -1 ? '?' : '&';
    const url = `${base + sep}productKey=${encodeURIComponent(productKey)}`;
    return safeSameOriginUrl(url, url);
}

/**
 * Renders one owner as a chip; an owner reached only through global sharing is marked.
 *
 * @param {BpoOwner} owner the owner to show
 * @returns {HTMLElement} the chip
 */
function ownerChip(owner) {
    const chip = el('span', 'chip bpo-chip', owner.ownerName);
    if (owner.orgUnitMember === false) {
        chip.classList.add('chip--external');
        const tip = i18n().notMemberHint;
        if (tip) {
            chip.title = tip;
        }
        chip.appendChild(
            el(
                'span',
                'visually-hidden',
                ` (${krtI18nText(i18n().notMember, 'krtBlueprintOverview.i18n.notMember')})`,
            ),
        );
    }
    return chip;
}

/**
 * Returns the companion details row a chip cell expands.
 *
 * @param {HTMLElement} cell the `.bpo-chips` cell
 * @returns {HTMLElement | null} the details row, or null when missing
 */
function detailsRowOf(cell) {
    const id = cell.getAttribute('data-more-for');
    return id ? document.getElementById(id) : null;
}

/**
 * Fills a row's chip cell with the first owners and the „+n weitere" toggle.
 *
 * @param {HTMLElement} cell the `.bpo-chips` cell
 * @param {BpoOwner[]} owners the row's owners
 * @returns {void}
 */
function renderChips(cell, owners) {
    clear(cell);
    cell.setAttribute('data-loaded', 'true');
    if (owners.length === 0) {
        cell.appendChild(
            el('span', 'bpo-note', krtI18nText(i18n().empty, 'krtBlueprintOverview.i18n.empty')),
        );
        return;
    }
    owners.slice(0, CHIP_LIMIT).forEach((owner) => {
        cell.appendChild(ownerChip(owner));
    });
    const rest = owners.slice(CHIP_LIMIT);
    const detailsRow = detailsRowOf(cell);
    if (rest.length === 0 || !detailsRow) {
        return;
    }
    const panel = detailsRow.querySelector('.bp-owners-panel');
    if (panel) {
        clear(panel);
        const list = el('div', 'bpo-chip-list');
        rest.forEach((owner) => {
            list.appendChild(ownerChip(owner));
        });
        panel.appendChild(list);
    }
    const moreLabel = krtI18nText(i18n().more, 'krtBlueprintOverview.i18n.more').replace(
        '{0}',
        String(rest.length),
    );
    const toggle = /** @type {HTMLButtonElement} */ (
        el('button', 'chip chip--primary chip-more', moreLabel)
    );
    toggle.type = 'button';
    toggle.setAttribute('aria-expanded', 'false');
    toggle.setAttribute('aria-controls', detailsRow.id);
    toggle.setAttribute('data-testid', 'bp-overview-more');
    toggle.addEventListener('click', () => {
        const open = !detailsRow.classList.contains('bp-expanded');
        detailsRow.classList.toggle('bp-expanded', open);
        toggle.setAttribute('aria-expanded', String(open));
        toggle.textContent = open
            ? krtI18nText(i18n().less, 'krtBlueprintOverview.i18n.less')
            : moreLabel;
    });
    cell.appendChild(toggle);
}

/**
 * Shows a loading or error line in a chip cell.
 *
 * @param {HTMLElement} cell the `.bpo-chips` cell
 * @param {'loading' | 'error'} state which line to show
 * @returns {void}
 */
function renderState(cell, state) {
    clear(cell);
    cell.setAttribute('data-loaded', state === 'error' ? 'false' : 'pending');
    cell.appendChild(
        el(
            'span',
            state === 'error' ? 'bpo-note bpo-note--error' : 'bpo-note',
            krtI18nText(i18n()[state], `krtBlueprintOverview.i18n.${state}`),
        ),
    );
}

/**
 * Starts queued owner reads until {@link MAX_PARALLEL} are in flight.
 *
 * @returns {void}
 */
function pump() {
    while (running < MAX_PARALLEL && queue.length > 0) {
        const cell = queue.shift();
        if (cell) {
            load(cell);
        }
    }
}

/**
 * Loads the owner chips and expansion panel once per rendered family row.
 *
 * @param {HTMLElement} cell the `.bpo-chips` cell
 * @returns {void}
 */
function load(cell) {
    const row = cell.closest('tr');
    const productKey = row ? row.getAttribute('data-product-key') : null;
    if (!productKey) {
        return;
    }
    running++;
    krtFetch
        .getJson(ownersUrl(productKey))
        .then((owners) => {
            if (!cell.isConnected) return;
            if (Array.isArray(owners)) {
                renderChips(cell, owners);
            } else {
                renderState(cell, 'error');
            }
        })
        .catch(() => {
            if (cell.isConnected) renderState(cell, 'error');
        })
        .finally(() => {
            running--;
            pump();
        });
}

/**
 * Queues a chip cell for loading unless it is loaded or already waiting.
 *
 * @param {HTMLElement} cell the `.bpo-chips` cell
 * @returns {void}
 */
function enqueue(cell) {
    if (!cell.isConnected || cell.getAttribute('data-loaded') !== 'false') {
        return;
    }
    renderState(cell, 'loading');
    queue.push(cell);
    pump();
}

/**
 * Wires every chip cell under `root`: cells load once they scroll into view.
 *
 * @param {ParentNode} root the subtree holding the rows
 * @returns {void}
 */
function wireRows(root) {
    const cells = /** @type {NodeListOf<HTMLElement>} */ (
        root.querySelectorAll('.bpo-chips[data-loaded="false"]')
    );
    if (typeof IntersectionObserver !== 'function') {
        cells.forEach(enqueue);
        return;
    }
    if (!observer) {
        observer = new IntersectionObserver(
            (entries, obs) => {
                entries.forEach((entry) => {
                    if (entry.isIntersecting) {
                        obs.unobserve(entry.target);
                        enqueue(/** @type {HTMLElement} */ (entry.target));
                    }
                });
            },
            { rootMargin: '200px 0px' },
        );
    }
    const obs = observer;
    cells.forEach((cell) => {
        obs.observe(cell);
    });
}

/**
 * Builds the swap URL of the search form, keeping the active page size.
 *
 * @param {HTMLFormElement} form the search form
 * @returns {string} the list URL to swap in
 */
function buildSearchUrl(form) {
    const input = /** @type {HTMLInputElement | null} */ (
        form.querySelector('input[type="search"]')
    );
    const params = new URLSearchParams();
    const search = input ? input.value.trim() : '';
    if (search) {
        params.set('search', search);
    }
    const category = new FormData(form).get('category');
    if (typeof category === 'string' && category) {
        params.set('category', category);
    }
    const fromUrl = new URLSearchParams(window.location.search).get('size');
    const hidden = /** @type {HTMLInputElement | null} */ (
        form.querySelector('input[name="size"]')
    );
    const size = fromUrl || (hidden ? hidden.value : '');
    if (size) {
        params.set('size', size);
    }
    const query = params.toString();
    return form.getAttribute('action') + (query ? `?${query}` : '');
}

/**
 * Applies a search or page change before processing any pending catalogue update.
 *
 * @param {string} url the list URL
 * @returns {Promise<void>} settles when the navigation finishes
 */
async function swapResults(url) {
    const [shown] = await results.refresh('catalogue', { navigateTo: url });
    if (shown) results.receiver?.flushReadyDeferred();
}

/**
 * Wires the live search: typing swaps the results after a short pause, Enter at once.
 *
 * @returns {void}
 */
function wireFilter() {
    const form = /** @type {HTMLFormElement | null} */ (
        document.getElementById('bp-overview-filter-form')
    );
    if (!form) {
        return;
    }
    /** @type {number | null} */
    let debounce = null;
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (debounce) {
            window.clearTimeout(debounce);
            debounce = null;
        }
        swapResults(buildSearchUrl(form));
    });
    form.querySelector('[name="category"]')?.addEventListener('change', () => form.requestSubmit());
    const input = form.querySelector('input[type="search"]');
    if (input) {
        input.addEventListener('input', () => {
            if (debounce) {
                window.clearTimeout(debounce);
            }
            debounce = window.setTimeout(() => {
                debounce = null;
                swapResults(buildSearchUrl(form));
            }, 300);
        });
    }
}

document.addEventListener('DOMContentLoaded', () => {
    wireRows(document);
    wireFilter();
    krtFetch.bindSwap({ container: `#${RESULTS_ID}`, history: true }, swapResults);
});

document.addEventListener('krt:swapped', (event) => {
    const container = event.detail && event.detail.container;
    if (container && container.id === RESULTS_ID) {
        observer?.disconnect();
        queue.length = 0;
        wireRows(container);
    }
});
