import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../../api/client';
import type { CurriculumNode } from '../../api/types';
import { ConfirmButton } from '../ConfirmButton';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { CompetencyForm } from './CompetencyForm';
import { CompetencyItem } from './CompetencyItem';
import { useCurriculumEdit } from './CurriculumEditContext';
import { NodeForm } from './NodeForm';

export interface SubjectScope {
  curriculumSubjectId: string;
  gradeFrom: number;
  gradeTo: number;
}

/** A section, topic or subtopic with its outcomes and children; edit controls only in an editable draft. */
export function NodeItem(props: {
  node: CurriculumNode;
  scope: SubjectScope;
  first: boolean;
  last: boolean;
}) {
  const n = props.node;
  const { t } = useTranslation();
  const { version, reload } = useCurriculumEdit();
  const { run, error, busy } = useAction(reload);
  const [renaming, setRenaming] = useState(false);
  const [title, setTitle] = useState(n.title);
  const empty = n.children.length === 0 && n.competencies.length === 0;
  const move = (direction: Schemas['MoveDirection']) =>
    void run(() =>
      call(
        client.POST('/curriculum-nodes/{id}/move', { params: { path: { id: n.id } }, body: { direction } }),
      ),
    );
  return (
    <li data-testid="node">
      {renaming ? (
        <form
          className="edit-form inline"
          onSubmit={async (e) => {
            e.preventDefault();
            const ok = await run(() =>
              call(
                client.PATCH('/curriculum-nodes/{id}', {
                  params: { path: { id: n.id } },
                  body: { title: title.trim() },
                }),
              ),
            );
            if (ok) setRenaming(false);
          }}
        >
          <label>
            {t('curricula.nodeTitle')}
            <input required maxLength={500} value={title} onChange={(e) => setTitle(e.target.value)} />
          </label>
          <button type="submit" disabled={busy}>
            {t('common.save')}
          </button>
          <button type="button" onClick={() => setRenaming(false)}>
            {t('common.cancel')}
          </button>
        </form>
      ) : (
        <span className="node-title">
          <span className="muted">{t(`nodeType.${n.nodeType}`)}</span> <strong>{n.title}</strong>
          {version.editable && (
            <span className="actions">
              <button type="button" className="small" onClick={() => setRenaming(true)}>
                {t('curricula.rename')}
              </button>
              <button
                type="button"
                className="small"
                disabled={busy || props.first}
                title={t('curricula.moveUp')}
                onClick={() => move('UP')}
              >
                {t('curricula.moveUp')}
              </button>
              <button
                type="button"
                className="small"
                disabled={busy || props.last}
                title={t('curricula.moveDown')}
                onClick={() => move('DOWN')}
              >
                {t('curricula.moveDown')}
              </button>
              <ConfirmButton
                label={t('curricula.delete')}
                question={t('curricula.confirmDelete', { name: n.title })}
                disabled={busy || !empty}
                title={empty ? undefined : t('curricula.deleteEmptyOnly')}
                onConfirm={() =>
                  void run(() =>
                    call(client.DELETE('/curriculum-nodes/{id}', { params: { path: { id: n.id } } })),
                  )
                }
              />
            </span>
          )}
        </span>
      )}
      <ErrorMessage error={error} />
      {n.competencies.length > 0 && (
        <ul className="competencies">
          {n.competencies.map((c) => (
            <CompetencyItem
              key={c.id}
              competency={c}
              gradeFrom={props.scope.gradeFrom}
              gradeTo={props.scope.gradeTo}
            />
          ))}
        </ul>
      )}
      {version.editable && (
        <div className="toolbar">
          <CompetencyForm nodeId={n.id} gradeFrom={props.scope.gradeFrom} gradeTo={props.scope.gradeTo} />
          <NodeForm
            curriculumSubjectId={props.scope.curriculumSubjectId}
            parentId={n.id}
            parentType={n.nodeType}
            label={t('curricula.addChild')}
          />
        </div>
      )}
      {n.children.length > 0 && <NodeList nodes={n.children} scope={props.scope} />}
    </li>
  );
}

export function NodeList(props: { nodes: CurriculumNode[]; scope: SubjectScope }) {
  return (
    <ul className="tree">
      {props.nodes.map((node, i) => (
        <NodeItem
          key={node.id}
          node={node}
          scope={props.scope}
          first={i === 0}
          last={i === props.nodes.length - 1}
        />
      ))}
    </ul>
  );
}
