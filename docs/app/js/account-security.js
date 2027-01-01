import { html, useEffect, useState } from './preact.js';
import { api, session } from './api.js';
import { ru, useStore, update, errorText, refreshAll, toast, go } from './core.js';
import { offlineRepository } from './offline.js';
import { inMax } from './max.js';
import { inTg } from './tg.js';

const tr = (r, e) => ru() ? r : e;
export const validPassword = (p) => p.length >= 8 && new TextEncoder().encode(p).length <= 72;

export function ActiveSessionsCard() {
  const s = useStore();
  const identity = session.revision();
  const [items, setItems] = useState(null);
  const [busy, setBusy] = useState(false);
  const [selected, setSelected] = useState(null);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  useEffect(() => { setItems(null); setSelected(null); setError(''); setMessage(''); setBusy(false); }, [identity]);
  const active = () => identity != null && session.revision() === identity;
  const run = async fn => {
    if (busy || !active()) return;
    setBusy(true); setError(''); setMessage('');
    try { await fn(); }
    catch(e) {
      if (active()) {
        setSelected(null);
        setItems(null);
        setError(e.http === 404 ? tr('Список недоступен или сессия уже завершена. Обновите список.', 'List unavailable or session already ended. Refresh the list.')
          : tr('Не удалось получить подтверждение сервера. Обновите список.', 'Server confirmation unavailable. Refresh the list.'));
      }
    } finally { if (active()) setBusy(false); }
  };
  const reload = async () => {
    const rows = await api.activeSessions();
    if (active()) { setItems(rows); setSelected(null); }
  };
  const canRevoke = items?.some(x => x.current);
  const date = value => new Date(value).toLocaleString(ru() ? 'ru-RU' : 'en-US');
  if (!s.signedIn || !identity) return null;
  return html`<h3>${tr('Активные сессии Svaga ID', 'Active Svaga ID sessions')}</h3>
    <div class="card col">
      <p class="small muted">${tr('Общие сессии Svaga ID. Завершение входа не удаляет библиотеку и прогресс. Названия устройств пока недоступны.', 'Shared Svaga ID sessions. Ending a session does not delete library or progress. Device names are not available yet.')}</p>
      ${error && html`<p role="alert">${error}</p>`}
      ${message && html`<p role="status">${message}</p>`}
      <button class="btn sec" disabled=${busy} onClick=${() => run(reload)}>${items === null ? tr('Показать сессии', 'Show sessions') : tr('Обновить список', 'Refresh list')}</button>
      ${items?.length === 0 && html`<p>${tr('Активных сессий нет.', 'No active sessions.')}</p>`}
      ${items && !canRevoke && html`<p class="small muted">${tr('Текущий вход не определён. Войдите заново, чтобы управлять другими сессиями.', 'Current session is unknown. Sign in again to manage other sessions.')}</p>`}
      ${items?.map(row => html`<div class="col" key=${row.id}>
        <strong>${row.current ? tr('Текущая сессия', 'Current session') : tr('Сессия', 'Session')} · ${row.id.slice(-8)}${row.legacy ? tr(' · старый формат', ' · legacy') : ''}</strong>
        <span class="small">${tr('Вход: ', 'Signed in: ')}${date(row.startedAt)}</span>
        <span class="small">${tr('Обновление токена: ', 'Token refreshed: ')}${date(row.refreshedAt)}</span>
        <span class="small">${tr('Истекает: ', 'Expires: ')}${date(row.expiresAt)}</span>
        ${!row.current && canRevoke && (selected === row.id ? html`
          <p role="alert">${tr('Завершить эту сессию? На другом устройстве потребуется повторный вход.', 'End this session? The other device will need to sign in again.')}</p>
          <button class="btn danger" disabled=${busy} onClick=${() => run(async () => {
            if (!active() || !items.some(x => x.current) || !items.some(x => x.id === selected && !x.current)) return;
            await api.revokeSession(selected);
            if (!active()) return;
            setItems(null); setSelected(null);
            setMessage(tr('Сессия завершена.', 'Session ended.'));
            await reload();
          })}>${tr('Подтвердить завершение', 'Confirm sign-out')}</button>
          <button class="btn sec" disabled=${busy} onClick=${() => setSelected(null)}>${tr('Отмена', 'Cancel')}</button>
        ` : html`<button class="btn sec" disabled=${busy} onClick=${() => setSelected(row.id)}>${tr('Завершить сессию', 'End session')}</button>`)}
      </div>`)}
    </div>`;
}

export function AccountSecurityCard() {
  const s = useStore();
  const [status, setStatus] = useState(null);
  const [mode, setMode] = useState('');
  const [email, setEmail] = useState('');
  const [sentTo, setSentTo] = useState('');
  const [code, setCode] = useState('');
  const [current, setCurrent] = useState('');
  const [password, setPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const reset = (m = '') => {
    setMode(m); setCode(''); setSentTo(''); setCurrent(''); setPassword('');
    setRepeat(''); setConfirmation(''); setMessage(''); setError('');
  };
  const load = async () => {
    const revision = session.revision();
    try {
      const st = await api.accountSecurity();
      if (session.revision() !== revision) return;
      if (typeof st.hasPassword !== 'boolean' || typeof st.emailVerified !== 'boolean' ||
          typeof st.canDelete !== 'boolean') throw new Error('invalid_response');
      setStatus(st); setEmail(st.email || ''); setError('');
    } catch (e) { if (session.revision() === revision) setError(errorText(e)); }
  };
  useEffect(() => { setStatus(null); reset(); load(); }, [s.profile?.id]);
  const run = async (fn) => {
    if (busy) return;
    setBusy(true); setError(''); setMessage('');
    const revision = session.revision();
    try { await fn(revision); }
    catch (e) { if (session.revision() === revision) setError(errorText(e)); }
    finally { setBusy(false); }
  };
  const finish = async (result, deleted, revision) => {
    if (result?.ok !== true || (!deleted && result.reauthenticate !== true)) throw new Error('invalid_response');
    if (session.revision() !== revision) return;
    const id = session.get().userId || s.profile?.id;
    // Prevent the mini-app from silently creating or signing into an account after logout.
    try {
      if (inMax) localStorage.setItem('svaga.max.manualLogout', '1');
      if (inTg) localStorage.setItem('svaga.telegram.manualLogout', '1');
    } catch { /* server-side revocation remains authoritative */ }
    reset();
    session.clear();
    update({ signedIn: false });
    go('#/library');
    if (deleted) {
      try { await offlineRepository.clear(id); }
      catch {
        toast(tr('Аккаунт удалён. Очистить данные на этом устройстве не удалось.', 'Account deleted, but local data could not be cleared.'));
        return;
      }
    }
    toast(deleted ? tr('Аккаунт удалён.', 'Account deleted.') : tr('Пароль сохранён. Войдите снова.', 'Password saved. Sign in again.'));
  };
  const field = (label, value, setter, type = 'text', auto = 'off') =>
    html`<label class="col small">${label}<input type=${type} autocomplete=${auto} value=${value} disabled=${busy} onInput=${(e) => setter(e.target.value)} /></label>`;
  const currentField = () => field(tr('Текущий пароль', 'Current password'), current, setCurrent, 'password', 'current-password');
  const pending = s.pendingSync > 0 || s.syncing;
  return html`<h3>${tr('Безопасность Svaga ID', 'Svaga ID security')}</h3>
    <div class="card col">
      ${error && html`<p role="alert" class="small">${error}</p>`}
      ${message && html`<p role="status" class="small">${message}</p>`}
      ${!status ? html`<button class="btn sec" disabled=${busy} onClick=${() => run(load)}>${tr('Обновить состояние', 'Retry')}</button>` : html`
        <p class="small">${status.emailVerified ? tr('Почта подтверждена: ', 'Verified email: ') + status.email : tr('Почта не подтверждена', 'Email not verified')}</p>
        ${!status.emailVerified && html`<button class="btn sec" disabled=${busy || !status.mailOn} onClick=${() => reset('email')}>${tr('Привязать почту', 'Link email')}</button>`}
        ${!status.mailOn && !status.emailVerified && html`<p class="muted small">${tr('Отправка писем временно недоступна.', 'Email delivery is unavailable.')}</p>`}
        ${(status.hasPassword || status.emailVerified) && html`<button class="btn sec" disabled=${busy} onClick=${() => reset('password')}>${status.hasPassword ? tr('Сменить пароль', 'Change password') : tr('Установить пароль', 'Set password')}</button>`}
        ${status.canDelete && html`<button class="btn danger" disabled=${busy} onClick=${() => reset('delete')}>${tr('Удалить аккаунт', 'Delete account')}</button>`}
        ${mode === 'email' && html`
          ${field(tr('Адрес почты', 'Email address'), email, (v) => { setEmail(v); setSentTo(''); setCode(''); }, 'email', 'email')}
          ${status.hasPassword && currentField()}
          <button class="btn sec" disabled=${busy || !email.trim() || (status.hasPassword && !current)} onClick=${() => run(async () => {
            await api.emailLinkSend(email, current); setSentTo(email.trim()); setCurrent(''); setMessage(tr('Код отправлен (15 минут).', 'Code sent (15 minutes).'));
          })}>${tr('Отправить код', 'Send code')}</button>
          ${sentTo && html`
            ${field(tr('Код из письма', 'Email code'), code, setCode, 'text', 'one-time-code')}
            <button class="btn" disabled=${busy || !/^\d{6}$/.test(code)} onClick=${() => run(async () => {
              const r = await api.emailLinkConfirm(sentTo, code);
              if (r?.ok !== true) throw new Error('invalid_response');
              reset(); await load(); refreshAll(); toast(tr('Почта привязана.', 'Email linked.'));
            })}>${tr('Подтвердить почту', 'Verify email')}</button>`}
        `}
        ${mode === 'password' && html`
          ${status.hasPassword && currentField()}
          ${field(tr('Новый пароль', 'New password'), password, setPassword, 'password', 'new-password')}
          ${field(tr('Повторите пароль', 'Repeat password'), repeat, setRepeat, 'password', 'new-password')}
          <p class="small muted">${tr('Не менее 8 символов (до 72 байт). После сохранения потребуется войти заново.', 'At least 8 characters (up to 72 bytes). Sign in again after saving.')}</p>
          ${pending && html`<p class="small">${tr('Дождитесь синхронизации библиотеки.', 'Wait for library sync.')}</p>`}
          <button class="btn" disabled=${busy || pending || !validPassword(password) || password !== repeat || (status.hasPassword && !current)} onClick=${() => run(async (revision) => {
            const userId = session.get().userId || s.profile?.id;
            if ((await offlineRepository.pending(userId)).length || s.syncing) {
              setMessage(tr('Дождитесь синхронизации библиотеки.', 'Wait for library sync.'));
              return;
            }
            if (session.revision() !== revision) return;
            const r = status.hasPassword ? await api.passwordChange(current, password) : await api.passwordSet(password);
            await finish(r, false, revision);
          })}>${tr('Сохранить пароль', 'Save password')}</button>`}
        ${mode === 'delete' && html`
          <p role="alert">${tr('Удаление необратимо: будет удалён общий Svaga ID и связанные с ним данные, включая Svaga Archive и Svaga Life. Введите DELETE для подтверждения.', 'This permanently deletes your shared Svaga ID and associated data, including Svaga Archive and Svaga Life. Type DELETE to confirm.')}</p>
          ${status.hasPassword && currentField()}
          ${field('DELETE', confirmation, setConfirmation)}
          <button class="btn danger" disabled=${busy || confirmation !== 'DELETE' || (status.hasPassword && !current)} onClick=${() => run(async (revision) => finish(await api.deleteAccount(current), true, revision))}>${tr('Удалить навсегда', 'Delete permanently')}</button>`}
        ${mode && html`<button class="btn sec" disabled=${busy} onClick=${() => reset()}>${tr('Отмена', 'Cancel')}</button>`}
      `}
    </div><${ActiveSessionsCard} key=${session.revision()} />`;
}
