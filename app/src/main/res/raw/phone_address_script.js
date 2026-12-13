const form = document.querySelector('form');
const submit = form.querySelector('button');
const status = document.getElementById('status');
let token = '';

function readQr() {
    const supplied = new URLSearchParams(location.hash.slice(1)).get('t') || '';
    if (!/^[a-f0-9]{32}$/.test(supplied)) return;
    token = supplied;
    history.replaceState(null, '', location.pathname);
    submit.disabled = false;
    status.textContent = '';
}

window.addEventListener('hashchange', readQr);
readQr();
form.addEventListener('submit', async event => {
    event.preventDefault();
    if (!token || submit.disabled) return;
    submit.disabled = true;
    const body = new URLSearchParams(new FormData(form));
    body.set('t', token);
    try {
        const response = await fetch('/address', { method: 'POST', body });
        status.textContent = await response.text();
        if (response.ok) {
            form.remove();
            return;
        }
    } catch {
        status.textContent = 'Не удалось отправить адрес. Проверьте подключение и попробуйте ещё раз.';
    }
    submit.disabled = false;
});
