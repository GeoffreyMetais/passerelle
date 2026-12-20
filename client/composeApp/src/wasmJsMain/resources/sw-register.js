if ('serviceWorker' in navigator) {
    window.addEventListener('load', () => {
        navigator.serviceWorker.register('./sw.js').catch(() => {});
    });
}
window.__passerelleConfigPromise = fetch('./config.json', { cache: 'no-store' })
    .then((res) => (res.ok ? res.text() : null))
    .catch(() => null);
window.__hidePasserelleSplash = function () {
    const el = document.getElementById('splash');
    if (el) {
        el.classList.add('hidden');
        setTimeout(() => el.remove(), 260);
    }
};
