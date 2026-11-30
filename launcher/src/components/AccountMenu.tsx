/**
 * The account switcher: drops from the profile button in the top bar.
 * Minecraft accounts first (switch with a click, remove with a confirm),
 * then adding one, then what's connected. Layout after OneClient's account
 * panel (PolyPlus `gui/AccountSwitcher.kt`, GPL-3.0) — the structure only.
 */
import { useCallback, useEffect, useRef, useState } from 'react';
import { CaretRight, Check, DiscordLogo, GlobeSimple, Trash, UserCircle, UserPlus, X } from '@phosphor-icons/react';
import { api, type Account, type SavedAccount, type Settings } from '../lib/api';
import PlayerHead from './PlayerHead';
import { FriendHead } from './SocialPane';
import { DevicePanel, useLogin } from './SignIn';

const errText = (e: unknown) => String(e).replace(/^Error: /, '');

export default function AccountMenu({
  open,
  onClose,
  anchor,
  account,
  skin,
  settings,
  onSettings,
  onAccountChange,
  onProfile,
  onOfflineSetup,
}: {
  open: boolean;
  onClose: () => void;
  /** the button that opens it: clicks on it aren't "outside" */
  anchor: React.RefObject<HTMLElement | null>;
  account: Account | null;
  skin: string | null;
  settings: Settings | null;
  onSettings: (patch: Partial<Settings>) => void;
  onAccountChange: () => Promise<void> | void;
  onProfile: () => void;
  /** where offline play gets unlocked (Settings) */
  onOfflineSetup: () => void;
}) {
  const ref = useRef<HTMLDivElement>(null);
  const [accounts, setAccounts] = useState<SavedAccount[]>([]);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [confirmId, setConfirmId] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const [discordAvailable, setDiscordAvailable] = useState(false);

  const refresh = useCallback(() => {
    void api.listAccounts().then(setAccounts).catch(() => setAccounts([]));
  }, []);
  const login = useLogin(async () => {
    await onAccountChange();
    refresh();
  });

  useEffect(() => {
    if (!open) return;
    setErr(null);
    setConfirmId(null);
    refresh();
    void api
      .getAppInfo()
      .then((i) => setDiscordAvailable(i.discordAvailable))
      .catch(() => undefined);
  }, [open, refresh]);

  // outside click and Escape close it; a sign-in in flight keeps it open
  useEffect(() => {
    if (!open) return;
    const onDown = (e: PointerEvent) => {
      const t = e.target as Node;
      if (ref.current?.contains(t) || anchor.current?.contains(t)) return;
      if (!login.busy) onClose();
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      if (confirmId) setConfirmId(null);
      else if (!login.busy) onClose();
    };
    document.addEventListener('pointerdown', onDown);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('pointerdown', onDown);
      document.removeEventListener('keydown', onKey);
    };
  }, [open, onClose, anchor, login.busy, confirmId]);

  if (!open) return null;

  const busy = busyId !== null || login.busy;
  const offlineName = settings?.offlineName.trim() ?? '';
  const offlineActive = !!account?.offline;

  const act = async (id: string, run: () => Promise<unknown>) => {
    setBusyId(id);
    setErr(null);
    try {
      await run();
      await onAccountChange();
      refresh();
    } catch (e) {
      setErr(errText(e));
    } finally {
      setBusyId(null);
      setConfirmId(null);
    }
  };

  return (
    <div ref={ref} className="win win--solid amenu" role="dialog" aria-label="Accounts">
      <div className="amenu__head">
        <span className="amenu__title">Accounts</span>
        <button className="amenu__x" onClick={onClose} aria-label="Close" disabled={login.busy}>
          <X size={16} weight="bold" />
        </button>
      </div>

      <div className="amenu__body scroll">
        <div className="amenu__section">Minecraft accounts</div>

        {accounts.length === 0 && !offlineName && (
          <p className="amenu__hint">No accounts yet. Add one below.</p>
        )}

        {accounts.map((a, i) => {
          const active = a.active && !offlineActive;
          const confirming = confirmId === a.uuid;
          return (
            <div
              key={a.uuid}
              className={['amenu__row', active ? 'is-active' : ''].join(' ')}
              style={{ '--i': i } as React.CSSProperties}
            >
              <button
                className="amenu__pick"
                disabled={busy || active}
                onClick={() => void act(a.uuid, () => api.switchAccount(a.uuid))}
                aria-label={`${a.username}, Microsoft account${active ? ', active' : ''}`}
              >
                {active ? <PlayerHead skin={skin} size={34} /> : <FriendHead uuid={a.uuid} size={34} />}
                <span className="amenu__who">
                  <span className="amenu__name">{a.username}</span>
                  <span className="amenu__kind">
                    {confirming ? 'Remove from this computer?' : busyId === a.uuid ? 'Switching…' : 'Microsoft'}
                  </span>
                </span>
              </button>
              {confirming ? (
                <span className="amenu__tools">
                  <button
                    className="amenu__icon amenu__icon--bad"
                    title={`Remove ${a.username}`}
                    aria-label={`Remove ${a.username}`}
                    onClick={() => void act(a.uuid, () => api.removeAccount(a.uuid))}
                  >
                    <Check size={16} weight="bold" />
                  </button>
                  <button
                    className="amenu__icon"
                    title={`Keep ${a.username}`}
                    aria-label={`Keep ${a.username}`}
                    onClick={() => setConfirmId(null)}
                  >
                    <X size={16} weight="bold" />
                  </button>
                </span>
              ) : active ? (
                <span className="amenu__tick" aria-hidden>
                  <Check size={16} weight="bold" />
                </span>
              ) : (
                <span className="amenu__tools">
                  <button
                    className="amenu__icon"
                    title={`Remove ${a.username}`}
                    aria-label={`Remove ${a.username}`}
                    disabled={busy}
                    onClick={() => setConfirmId(a.uuid)}
                  >
                    <Trash size={16} weight="bold" />
                  </button>
                </span>
              )}
            </div>
          );
        })}

        {offlineName && (
          <div
            className={['amenu__row', offlineActive ? 'is-active' : ''].join(' ')}
            style={{ '--i': accounts.length } as React.CSSProperties}
          >
            <button
              className="amenu__pick"
              disabled={busy || offlineActive}
              onClick={() => void act('offline', api.useOfflineAccount)}
              aria-label={`${offlineName}, offline account${offlineActive ? ', active' : ''}`}
            >
              <PlayerHead skin={offlineActive ? skin : null} size={34} />
              <span className="amenu__who">
                <span className="amenu__name">{offlineName}</span>
                <span className="amenu__kind">{busyId === 'offline' ? 'Switching…' : 'Offline · singleplayer and offline servers'}</span>
              </span>
            </button>
            {offlineActive && (
              <span className="amenu__tick" aria-hidden>
                <Check size={16} weight="bold" />
              </span>
            )}
          </div>
        )}

        <button className="amenu__drill" disabled={busy} onClick={() => void login.start()}>
          <GlobeSimple size={18} weight="bold" />
          <span>{login.busy ? 'Waiting for Microsoft…' : 'Add Microsoft account'}</span>
          <CaretRight size={14} weight="bold" className="amenu__caret" />
        </button>
        {login.busy && (
          <div className="amenu__device">
            <DevicePanel auth={login.auth} />
            <button className="amenu__link" onClick={() => void login.cancel()}>
              Cancel
            </button>
          </div>
        )}
        {!offlineName && (
          <button
            className="amenu__drill"
            disabled={busy}
            onClick={() => {
              onClose();
              onOfflineSetup();
            }}
          >
            <UserPlus size={18} weight="bold" />
            <span className="amenu__drill-text">
              Add offline account
              <span className="amenu__kind">Unlock offline play with a code in Settings</span>
            </span>
            <CaretRight size={14} weight="bold" className="amenu__caret" />
          </button>
        )}

        {(err || login.err) && <p className="amenu__err">{err ?? login.err}</p>}

        <div className="amenu__section amenu__section--rule">Connected</div>
        <div className="amenu__row amenu__row--static">
          <span className="amenu__svc">
            <DiscordLogo size={20} weight="fill" />
          </span>
          <span className="amenu__who">
            <span className="amenu__name">Discord</span>
            <span className="amenu__kind">
              {discordAvailable ? 'Rich Presence: your version and server' : 'Not available in this build'}
            </span>
          </span>
          <button
            role="switch"
            aria-checked={discordAvailable && !!settings?.discordRpc}
            aria-label="Discord Rich Presence"
            className={['amenu__switch', discordAvailable && settings?.discordRpc ? 'is-on' : ''].join(' ')}
            disabled={!discordAvailable || !settings}
            onClick={() => onSettings({ discordRpc: !settings?.discordRpc })}
          />
        </div>

        <button
          className="amenu__drill amenu__drill--foot"
          onClick={() => {
            onClose();
            onProfile();
          }}
        >
          <UserCircle size={18} weight="bold" />
          <span>Profile and sign out</span>
          <CaretRight size={14} weight="bold" className="amenu__caret" />
        </button>
      </div>
    </div>
  );
}
