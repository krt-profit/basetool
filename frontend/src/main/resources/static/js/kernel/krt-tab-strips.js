/** The horizontally scrolling tab strips that show a scroll cue at a clipped edge. */
const STRIPS = '.tab-nav';

/** The current entries of the strips that are scrolled to them. */
const CURRENT =
    '.tab-nav > .active, .tab-nav > [aria-current="page"], .krt-segmented > [aria-current="page"]';

/**
 * Sets `is-clipped-start` and `is-clipped-end` on a strip from its scroll position, so the
 * stylesheet fades exactly the edges behind which tabs are hidden.
 *
 * @param {HTMLElement} strip the tab strip
 */
function markClippedEdges(strip) {
    const max = strip.scrollWidth - strip.clientWidth;
    const left = Math.abs(strip.scrollLeft);
    strip.classList.toggle('is-clipped-start', max > 1 && left > 1);
    strip.classList.toggle('is-clipped-end', max > 1 && left < max - 1);
}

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
 * Brings the current tab of every strip into view and keeps the clipped-edge marks current across
 * scrolling, resizes and tabs that appear or disappear, for the strips of the page and those a
 * fragment swap brings in.
 */
export function trackTabStrips() {
    /** @type {WeakSet<HTMLElement>} */
    const tracked = new WeakSet();
    const observer = new ResizeObserver((entries) => {
        for (const entry of entries) {
            const strip = entry.target.closest(STRIPS);
            if (strip instanceof HTMLElement) markClippedEdges(strip);
        }
    });

    /** @param {ParentNode} root the document, or a container whose content was just swapped */
    function show(root) {
        for (const tab of root.querySelectorAll(CURRENT)) {
            const strip = tab.parentElement;
            if (tab instanceof HTMLElement && strip) reveal(strip, tab);
        }
        for (const strip of root.querySelectorAll(STRIPS)) {
            if (!(strip instanceof HTMLElement)) continue;
            if (!tracked.has(strip)) {
                tracked.add(strip);
                strip.addEventListener('scroll', () => markClippedEdges(strip), { passive: true });
                observer.observe(strip);
            }
            for (const tab of strip.children) observer.observe(tab);
            markClippedEdges(strip);
        }
    }

    show(document);
    document.addEventListener('krt:swapped', (event) => {
        const container = event.detail.container;
        if (container) show(container);
    });
}
