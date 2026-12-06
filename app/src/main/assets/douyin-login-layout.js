(() => {
    const trustedHost = location.hostname === 'douyin.com' ||
        location.hostname.endsWith('.douyin.com') ||
        location.hostname === 'sso.bytedance.com' || location.hostname === 'passport.bytedance.com';
    if (location.protocol !== 'https:' || !trustedHost || document.getElementById('md-login-viewport')) return;

    const style = document.createElement('style');
    style.id = 'md-login-viewport';
    const panelLayout = '[data-md-login-panel] { flex: none !important; margin: auto !important; }';
    style.textContent = panelLayout;
    document.head.appendChild(style);

    let host;
    let panel;
    let framePending = false;

    function fit() {
        framePending = false;
        const next = Array.from(document.querySelectorAll('[id^="login-full-panel-"]')).map(root =>
            root.querySelector('#login-panel-new, #login-panel') || root.querySelector('#douyin-login-new-id')
        ).find(card => card && card.offsetWidth && card.offsetHeight && getComputedStyle(card).visibility === 'visible');
        if (panel !== next) {
            if (panel) panel.removeAttribute('data-md-login-panel');
            if (host) host.removeAttribute('data-md-login-host');
            panel = next;
            host = next && next.parentElement;
        }
        if (!panel || !host) return;

        const root = document.documentElement;
        const visual = window.visualViewport;
        // Keep the layout viewport during manual zoom, so zooming still enlarges the form.
        const viewport = visual && visual.width >= root.clientWidth - 2 ? visual : null;
        const inset = 12;
        const width = (viewport ? viewport.width : root.clientWidth) - inset * 2;
        const height = (viewport ? viewport.height : root.clientHeight) - inset * 2;
        if (width <= 0 || height <= 0) return;

        const scrollTop = host.scrollTop;
        const measuring = 'data-md-login-measuring';
        panel.setAttribute('data-md-login-panel', '');
        panel.setAttribute(measuring, '');
        const naturalWidth = panel.offsetWidth;
        const naturalHeight = panel.offsetHeight;
        // Keep the panel's own site scale, independent of the wrapper's keyboard animation.
        const transform = getComputedStyle(panel).transform;
        const preferredScale = Math.abs(parseFloat(transform.slice(transform.indexOf('(') + 1))) || 1;
        if (!naturalWidth || !naturalHeight) {
            panel.removeAttribute(measuring);
            return;
        }
        const focused = document.activeElement;
        const editing = focused && focused.matches('input, textarea') && panel.contains(focused);
        const widthScale = Math.min(preferredScale, width / naturalWidth);
        const scale = editing ? widthScale : Math.min(widthScale, Math.max(1, height / naturalHeight));

        style.textContent = `${panelLayout}
            [data-md-login-host] {
                position: fixed !important;
                left: ${(viewport ? viewport.offsetLeft : 0) + inset}px !important;
                top: ${(viewport ? viewport.offsetTop : 0) + inset}px !important;
                right: auto !important; bottom: auto !important;
                width: ${width}px !important; height: ${height}px !important;
                display: flex !important; overflow: auto !important;
                transform: none !important;
                overscroll-behavior: contain;
            }
            [data-md-login-panel]:not([${measuring}]) {
                transform: none !important; zoom: ${scale} !important;
            }`;
        host.setAttribute('data-md-login-host', '');
        panel.removeAttribute(measuring);
        host.scrollTop = scrollTop;

        if (editing) {
            const input = focused.getBoundingClientRect();
            const visible = host.getBoundingClientRect();
            if (input.bottom > visible.bottom - inset) host.scrollTop += input.bottom - visible.bottom + inset;
            else if (input.top < visible.top + inset) host.scrollTop -= visible.top + inset - input.top;
        }
    }

    function scheduleFit() {
        if (framePending) return;
        framePending = true;
        requestAnimationFrame(fit);
    }

    new MutationObserver(scheduleFit).observe(document.body, {
        subtree: true, childList: true, attributes: true,
        attributeFilter: ['class', 'style', 'hidden', 'aria-hidden']
    });
    window.addEventListener('resize', scheduleFit);
    if (window.visualViewport) {
        window.visualViewport.addEventListener('resize', scheduleFit);
        window.visualViewport.addEventListener('scroll', scheduleFit);
    }
    document.addEventListener('focusin', scheduleFit);
    document.addEventListener('focusout', scheduleFit);
    scheduleFit();
})();
