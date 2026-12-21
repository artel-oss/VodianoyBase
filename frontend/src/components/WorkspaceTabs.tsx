import { useState } from 'react';
import { Check, FolderKanban, Pencil, Plus, Trash2 } from 'lucide-react';
import { api } from '../api/client';
import type { WorkspaceView } from '../api/types';
import { useI18n } from '../i18n';
import { Modal } from './Modal';
import { useToast } from './Toasts';

interface Props {
  workspaces: WorkspaceView[];
  /** reload the workspace list, environments and graph after a change */
  onChanged: () => Promise<void> | void;
  /** called before reload after switching/creating/deleting a workspace (clear selection and modals) */
  onSwitched: () => void;
}

type DialogState = { kind: 'create' } | { kind: 'rename'; workspace: WorkspaceView } | null;

/**
 * Workspace tabs. Each workspace has its own environments, remembered active environment and therefore its own
 * commit graph, branches and change list. The server keeps the active workspace, so every client sees the same tab.
 */
export function WorkspaceTabs({ workspaces, onChanged, onSwitched }: Props) {
  const { t } = useI18n();
  const toast = useToast();
  const active = workspaces.find((w) => w.active) ?? null;
  const [dialog, setDialog] = useState<DialogState>(null);
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false);
  const [switching, setSwitching] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function switchTo(id: string) {
    if (id === active?.id || switching) return;
    setSwitching(true);
    try {
      await api.activateWorkspace(id);
      onSwitched();
      await onChanged();
    } catch (e) {
      toast.error((e as Error).message);
    } finally {
      setSwitching(false);
    }
  }

  function openCreate() {
    setName('');
    setError(null);
    setDialog({ kind: 'create' });
  }

  function openRename() {
    if (!active) return;
    setName(active.name);
    setError(null);
    setDialog({ kind: 'rename', workspace: active });
  }

  async function save() {
    if (!dialog || busy) return;
    const trimmed = name.trim();
    if (!trimmed) {
      setError(t('workspaces.nameRequired'));
      return;
    }
    setBusy(true);
    setError(null);
    try {
      if (dialog.kind === 'create') {
        const saved = await api.addWorkspace(trimmed);
        toast.success(t('workspaces.created', { name: saved.name }));
        setDialog(null);
        onSwitched();
        await onChanged();
      } else {
        const saved = await api.renameWorkspace(dialog.workspace.id, trimmed);
        toast.success(t('workspaces.renamed', { name: saved.name }));
        setDialog(null);
        await onChanged();
      }
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (!active || busy || workspaces.length <= 1 || active.environmentCount > 0) return;
    if (!window.confirm(t('workspaces.removeConfirm', { name: active.name }))) return;
    setBusy(true);
    try {
      await api.deleteWorkspace(active.id);
      toast.success(t('workspaces.removed', { name: active.name }));
      onSwitched();
      await onChanged();
    } catch (e) {
      toast.error((e as Error).message);
    } finally {
      setBusy(false);
    }
  }

  const deleteBlocked = !active || workspaces.length <= 1 || active.environmentCount > 0;
  const deleteTitle =
    workspaces.length <= 1 ? t('workspaces.deleteLast') : active && active.environmentCount > 0 ? t('workspaces.deleteNotEmpty') : t('workspaces.remove');

  return (
    <>
      <div
        className="flex min-h-9 shrink-0 items-center gap-1 overflow-x-auto border-b border-kraken-line bg-kraken-panel px-3 py-1"
        role="tablist"
        aria-label={t('workspaces.barLabel')}
      >
        <FolderKanban size={13} className="shrink-0 text-gray-500" aria-hidden="true" />
        <span className="mr-1 shrink-0 text-[10.5px] font-medium uppercase tracking-wide text-gray-500">{t('workspaces.label')}</span>
        {workspaces.map((w) => (
          <button
            key={w.id}
            type="button"
            role="tab"
            aria-selected={w.active}
            data-testid="workspace-tab"
            data-workspace-id={w.id}
            disabled={switching}
            title={t('workspaces.tabTitle', { name: w.name, count: w.environmentCount })}
            onClick={() => void switchTo(w.id)}
            className={`inline-flex h-7 shrink-0 items-center gap-1.5 rounded-t-md border-b-2 px-2.5 text-[12px] transition-colors disabled:cursor-wait ${
              w.active
                ? 'border-teal-400 bg-kraken-raised text-gray-100'
                : 'border-transparent text-gray-400 hover:bg-kraken-hover hover:text-gray-200'
            }`}
          >
            <span className="max-w-[220px] truncate">{w.name}</span>
            <span className={`rounded px-1 text-[10px] ${w.active ? 'bg-teal-500/20 text-teal-200' : 'bg-kraken-bg text-gray-500'}`}>
              {w.environmentCount}
            </span>
          </button>
        ))}
        <button
          type="button"
          className="btn btn-ghost h-7 shrink-0 px-1.5"
          onClick={openCreate}
          disabled={switching || busy}
          title={t('workspaces.add')}
          aria-label={t('workspaces.add')}
        >
          <Plus size={14} />
        </button>
        {active && (
          <button
            type="button"
            className="btn btn-ghost h-7 shrink-0 px-1.5"
            onClick={openRename}
            disabled={switching || busy}
            title={t('workspaces.rename')}
            aria-label={t('workspaces.rename')}
          >
            <Pencil size={13} />
          </button>
        )}
        {active && (
          <button
            type="button"
            className="btn btn-ghost h-7 shrink-0 px-1.5 text-gray-500 hover:text-red-300 disabled:opacity-40"
            onClick={() => void remove()}
            disabled={deleteBlocked || switching || busy}
            title={deleteTitle}
            aria-label={t('workspaces.remove')}
          >
            <Trash2 size={13} />
          </button>
        )}
        <span className="ml-auto hidden shrink-0 pl-3 text-[10.5px] text-gray-500 xl:inline">{t('workspaces.scopeHint')}</span>
      </div>

      {dialog && (
        <Modal
          title={dialog.kind === 'create' ? t('workspaces.createTitle') : t('workspaces.renameTitle')}
          subtitle={dialog.kind === 'create' ? t('workspaces.createSubtitle') : t('workspaces.renameSubtitle')}
          onClose={() => {
            if (!busy) setDialog(null);
          }}
          width="max-w-md"
          footer={
            <>
              <span className="flex-1" />
              <button type="button" className="btn" onClick={() => setDialog(null)} disabled={busy}>
                {t('common.cancel')}
              </button>
              <button type="button" className="btn btn-primary" onClick={() => void save()} disabled={busy || !name.trim()}>
                {dialog.kind === 'create' ? <Plus size={14} /> : <Check size={14} />}
                {dialog.kind === 'create' ? t('workspaces.add') : t('common.save')}
              </button>
            </>
          }
        >
          <form
            className="flex flex-col gap-3"
            onSubmit={(e) => {
              e.preventDefault();
              void save();
            }}
          >
            <label>
              <span className="label">{t('workspaces.name')}</span>
              <input
                className="input"
                autoFocus
                maxLength={80}
                value={name}
                placeholder={t('workspaces.namePlaceholder')}
                onChange={(e) => setName(e.target.value)}
              />
            </label>
            {error && <p className="rounded-md border border-red-800 bg-red-950/40 px-3 py-2 text-[12.5px] text-red-200">{error}</p>}
          </form>
        </Modal>
      )}
    </>
  );
}
