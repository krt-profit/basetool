const container = document.getElementById('redoc');
const header = document.querySelector('.site-header');

/**
 * Loads the Redoc bundle the page names and renders the page's OpenAPI document into the container.
 *
 * @returns {Promise<void>}
 */
async function renderReference() {
    const { init } = await import(new URL(container.dataset.bundle, document.baseURI).href);
    await init(
        container.dataset.spec,
        {
            disableTelemetry: true,
            scrollYOffset: () => header.offsetHeight,
            navigation: { actions: { items: ['copy'] } },
        },
        container,
    );
}

try {
    await renderReference();
} catch (error) {
    document.getElementById('reference-failed').hidden = false;
    throw error;
}
