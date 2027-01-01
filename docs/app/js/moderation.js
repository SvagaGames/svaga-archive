import { html, useState } from './preact.js';
import { session } from './api.js';
import { ru, toast, errorText } from './core.js';

const tr = (r, e) => ru() ? r : e;
export function ModerationAction({ label, question, action, success, changed, disabled = false }) {
  const identity = session.revision();
  const [confirm, setConfirm] = useState(null);
  const [busy, setBusy] = useState(false);
  const active = () => identity !== null && identity === session.revision();
  async function submit() {
    if (busy || disabled || !active() || confirm !== identity) return;
    setBusy(true);
    try {
      await action();
      if (!active()) return;
      setConfirm(null);
      if (success) toast(success);
      if (changed) await changed();
    } catch (e) {
      if (active()) { setConfirm(null); toast(errorText(e)); }
    } finally { setBusy(false); }
  }
  return html`<span class="col">
    ${confirm === identity && identity !== null ? html`<span class="small" role="alert">${question}</span>
      <span class="row gap"><button class="btn sec small" disabled=${busy || disabled} onClick=${submit}>${tr('Подтвердить', 'Confirm')}</button>
      <button class="btn sec small" disabled=${busy} onClick=${() => setConfirm(null)}>${tr('Отмена', 'Cancel')}</button></span>`
      : html`<button class="link small" disabled=${disabled || busy} onClick=${() => { if (active()) setConfirm(identity); }}>${label}</button>`}
  </span>`;
}
export function ReportAction({ action }) {
  return html`<${ModerationAction}
    label=${tr('Пожаловаться', 'Report')}
    question=${tr('Отправить жалобу модераторам?', 'Send a report to moderators?')}
    success=${tr('Жалоба принята.', 'Report received.')} action=${action} />`;
}
