(() => {
    const trustedHost = location.hostname === 'douyin.com' ||
        location.hostname.endsWith('.douyin.com') ||
        location.hostname === 'sso.bytedance.com' || location.hostname === 'passport.bytedance.com';
    if (location.protocol !== 'https:' || !trustedHost || document.getElementById('md-login-layout')) return;

    const style = document.createElement('style');
    style.id = 'md-login-layout';
    style.textContent = '[data-md-login-shift] { translate: 0 var(--md-login-shift) !important; }';
    document.head.appendChild(style);

    const phoneInput = 'input[type="tel"], input[autocomplete="tel"], input[autocomplete="username"],' +
        'input[placeholder*="手机号"], input[placeholder*="手机号码"], input[placeholder*="账号"],' +
        'input[aria-label*="手机号"]';
    const codeInput = 'input[autocomplete="one-time-code"], input[placeholder*="验证码"], input[aria-label*="验证码"]';
    let adjustedCard;
    let framePending = false;

    function findCard(field) {
        const fieldRect = field.getBoundingClientRect();
        if (!fieldRect.width || !fieldRect.height || getComputedStyle(field).visibility !== 'visible') return;
        let card;
        for (let parent = field.parentElement; parent && parent !== document.body; parent = parent.parentElement) {
            const rect = parent.getBoundingClientRect();
            if (rect.width > fieldRect.width * 2.8 || rect.height > Math.max(850, innerHeight)) break;
            const controls = parent.querySelectorAll('button, [role="button"]');
            if (parent.querySelector(codeInput) ||
                [...controls].some(button => /^(登录|登錄|确认登录)$/.test(button.textContent.trim()))) {
                card = parent;
            }
        }
        return card;
    }

    function fit() {
        framePending = false;
        if (adjustedCard) {
            adjustedCard.removeAttribute('data-md-login-shift');
            adjustedCard.style.removeProperty('--md-login-shift');
            adjustedCard = null;
        }
        const visibleTop = window.visualViewport?.offsetTop ?? 0;
        for (const field of document.querySelectorAll(phoneInput)) {
            const card = findCard(field);
            if (!card) continue;
            const bounds = card.getBoundingClientRect();
            const inset = visibleTop + 14;
            if (bounds.top >= inset) continue;
            card.style.setProperty('--md-login-shift', (inset - bounds.top) + 'px');
            card.setAttribute('data-md-login-shift', '');
            adjustedCard = card;
            break;
        }
    }

    function scheduleFit() {
        if (framePending) return;
        framePending = true;
        requestAnimationFrame(fit);
    }

    new MutationObserver(scheduleFit).observe(document.body, {
        subtree: true, childList: true, attributes: true,
        attributeFilter: ['class', 'hidden', 'aria-hidden', 'placeholder', 'type']
    });
    window.addEventListener('resize', scheduleFit);
    window.visualViewport?.addEventListener('resize', scheduleFit);
    scheduleFit();
})();
