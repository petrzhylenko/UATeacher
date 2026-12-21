import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../../api/client';
import type { NodeType } from '../../api/types';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { useCurriculumEdit } from './CurriculumEditContext';

const LEVELS: NodeType[] = ['SECTION', 'TOPIC', 'SUBTOPIC'];

/** Levels that may sit under a parent of this type (section → topic → subtopic, ARCH-02 C4). */
export function childLevels(parent?: NodeType): NodeType[] {
  return parent ? LEVELS.slice(LEVELS.indexOf(parent) + 1) : LEVELS;
}

export function NodeForm(props: {
  curriculumSubjectId: string;
  parentId?: string;
  parentType?: NodeType;
  label: string;
}) {
  const { t } = useTranslation();
  const { version, reload } = useCurriculumEdit();
  const levels = childLevels(props.parentType);
  const [open, setOpen] = useState(false);
  const [nodeType, setNodeType] = useState<NodeType>(levels[0] ?? 'SUBTOPIC');
  const [title, setTitle] = useState('');
  const { run, error, busy } = useAction(reload);
  if (levels.length === 0) return null;
  if (!open)
    return (
      <button type="button" className="small" onClick={() => setOpen(true)}>
        {props.label}
      </button>
    );
  return (
    <form
      className="edit-form inline"
      onSubmit={async (e) => {
        e.preventDefault();
        const ok = await run(() =>
          call(
            client.POST('/curriculum-versions/{id}/nodes', {
              params: { path: { id: version.id } },
              body: {
                curriculumSubjectId: props.curriculumSubjectId,
                parentId: props.parentId,
                nodeType,
                title: title.trim(),
              },
            }),
          ),
        );
        if (ok) {
          setTitle('');
          setOpen(false);
        }
      }}
    >
      <label>
        {t('curricula.nodeType')}
        <select value={nodeType} onChange={(e) => setNodeType(e.target.value as NodeType)}>
          {levels.map((l) => (
            <option key={l} value={l}>
              {t(`nodeType.${l}`)}
            </option>
          ))}
        </select>
      </label>
      <label>
        {t('curricula.nodeTitle')}
        <input required maxLength={500} value={title} onChange={(e) => setTitle(e.target.value)} />
      </label>
      <ErrorMessage error={error} />
      <button type="submit" disabled={busy}>
        {t('curricula.add')}
      </button>
      <button type="button" onClick={() => setOpen(false)}>
        {t('common.cancel')}
      </button>
    </form>
  );
}
