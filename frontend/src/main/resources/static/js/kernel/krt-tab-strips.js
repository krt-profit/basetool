/** The current entries of the strips that are scrolled to them. */
const CURRENT =
    '.tab-nav > .active, .tab-nav > [aria-current="page"], .krt-segmented > [aria-current="page"]';

/**
 * Scrolls a strip to its current tab, never the page: the tab stands in the middle, or shows its
 * beginning when it is wider than the strip.
 *
 * @param {HTMLElement} strip the strip
 * @param {HTMLElement} tab its current tab
 */
function reveal(strip, tab) {
    if (strip.scrollWidth <= strip.clientWidth) return;
    const { left, right, width } = tab.getBoundingClientRect();
    const box = strip.getBoundingClientRect();
    if (left >= box.left && right <= box.right) return;
    const margin =
        width > box.width
            ? Number.parseFloat(getComputedStyle(strip).paddingInlineStart)
            : (box.width - width) / 2;
    strip.scrollLeft += left - box.left - margin;
}

/**
 * Brings a tab into view in its strip, for a page that chooses the current tab itself.
 *
 * @param {HTMLElement} tab the tab
 */
export function revealTab(tab) {
    if (tab.parentElement) reveal(tab.parentElement, tab);
}

/** @param {ParentNode} root the document, or a container whose content was just swapped */
function revealIn(root) {
    for (const tab of root.querySelectorAll(CURRENT)) {
        if (tab instanceof HTMLElement) revealTab(tab);
    }
}

/**
 * Brings the current tab of every strip into view, for the strips of the page and those a fragment
 * swap brings in.
 */
export function revealCurrentTabs() {
    revealIn(document);
    document.addEventListener('krt:swapped', (event) => {
        const container = event.detail.container;
        if (container) revealIn(container);
    });
}
