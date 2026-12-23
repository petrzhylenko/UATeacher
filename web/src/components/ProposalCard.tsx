import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { CompetencyPayload, DependencyPayload, LessonPayload, Proposal } from '../api/types';

interface Props {
  proposal: Proposal;
  selected: boolean;
  busy: boolean;
  onSelect: () => void;
  onApprove: () => void;
  onReject: () => void;
  onEdit: (payload: CompetencyPayload | LessonPayload) => void;
}

export function ProposalCard({ proposal: p, selected, busy, onSelect, onApprove, onReject, onEdit }: Props) {
  const { t } = useTranslation();
  const [editing, setEditing] = useState(false);
  // The payload follows the AI schema of the proposal type (contracts/ai), which the API leaves free-form.
  const payload = (p.editedPayload ?? p.payload) as CompetencyPayload | LessonPayload;
  const decided = p.status !== 'PENDING';
  const percent = p.confidence == null ? null : Math.round(p.confidence * 100);
  const link = p.type === 'COMPETENCY_DEPENDENCY';
  return (
    <article
      className={`proposal ${selected ? 'selected' : ''} status-${p.status.toLowerCase()}`}
      onClick={onSelect}
      data-testid="proposal"
    >
      <header>
        <span className="badge">{t(`proposalStatus.${p.status}`)}</span>
        <span>{t('common.page', { page: p.sourcePage })}</span>
        {percent != null && <span>{t('review.confidence', { percent })}</span>}
        {!link && (
          <span className={p.quoteVerified ? 'ok' : 'warn'}>
            {p.quoteVerified ? t('review.quoteOk') : t('review.quoteMissing')}
          </span>
        )}
      </header>
      {p.issues.length > 0 && (
        <ul className="issues">
          {p.issues.map((i) => (
            <li key={i}>{t(`issue.${i}`, { defaultValue: i })}</li>
          ))}
        </ul>
      )}
      {editing ? (
        <EditForm
          proposal={p}
          payload={payload}
          onCancel={() => setEditing(false)}
          onSave={(v) => {
            setEditing(false);
            onEdit(v);
          }}
        />
      ) : link ? (
        <DependencyView d={p.payload as unknown as DependencyPayload} />
      ) : p.type === 'COMPETENCY' ? (
        <CompetencyView c={payload as CompetencyPayload} />
      ) : (
        <LessonView l={payload as LessonPayload} />
      )}
      {p.status !== 'APPLIED' && !editing && (
        <footer onClick={(e) => e.stopPropagation()}>
          <button onClick={onApprove} disabled={busy || p.status === 'APPROVED'}>
            {t('review.approve')}
          </button>
          {!link && (
            <button onClick={() => setEditing(true)} disabled={busy}>
              {t('review.edit')}
            </button>
          )}
          <button onClick={onReject} disabled={busy || (decided && p.status === 'REJECTED')}>
            {t('review.reject')}
          </button>
        </footer>
      )}
    </article>
  );
}

function CompetencyView({ c }: { c: CompetencyPayload }) {
  return (
    <div>
      <div className="path">{c.nodePath.join(' / ')}</div>
      <p>
        {c.code && <strong>[{c.code}] </strong>}
        {c.statement}
      </p>
    </div>
  );
}

function DependencyView({ d }: { d: DependencyPayload }) {
  const { t } = useTranslation();
  return (
    <div>
      <div className="path">
        {t('review.prerequisite')} · <span className="badge">{t(`strength.${d.strength}`)}</span>
      </div>
      <p>
        {t('review.dependency', { prerequisite: d.prerequisiteStatement, competency: d.competencyStatement })}
      </p>
      {d.rationale && <p className="muted">{d.rationale}</p>}
    </div>
  );
}

function LessonView({ l }: { l: LessonPayload }) {
  const { t } = useTranslation();
  return (
    <div>
      <h4>
        {l.label} {l.title} <small>{t('common.pages', { first: l.firstPage, last: l.lastPage })}</small>
      </h4>
      <ul className="materials">
        {l.materials.map((m, i) => (
          <li key={i} className={m.quoteVerified === false ? 'warn' : ''}>
            <strong>
              {t(`materialKind.${m.kind}`)} {m.label}
            </strong>{' '}
            — {m.summaryUk} <small>({t('common.page', { page: m.page })})</small>
          </li>
        ))}
      </ul>
      <small>{t('review.competencies', { count: l.competencyIds.length })}</small>
    </div>
  );
}

function EditForm({
  proposal,
  payload,
  onSave,
  onCancel,
}: {
  proposal: Proposal;
  payload: CompetencyPayload | LessonPayload;
  onSave: (p: CompetencyPayload | LessonPayload) => void;
  onCancel: () => void;
}) {
  const { t } = useTranslation();
  const isCompetency = proposal.type === 'COMPETENCY';
  const c = payload as CompetencyPayload;
  const l = payload as LessonPayload;
  const [code, setCode] = useState(isCompetency ? c.code : '');
  const [statement, setStatement] = useState(isCompetency ? c.statement : l.title);
  const [path, setPath] = useState(isCompetency ? c.nodePath.join(' / ') : '');
  return (
    <form
      onClick={(e) => e.stopPropagation()}
      onSubmit={(e) => {
        e.preventDefault();
        if (isCompetency) {
          onSave({
            ...c,
            code,
            statement,
            nodePath: path
              .split('/')
              .map((s) => s.trim())
              .filter(Boolean),
          });
        } else {
          onSave({ ...l, title: statement });
        }
      }}
    >
      {isCompetency && (
        <>
          <label>
            {t('review.code')}
            <input value={code} onChange={(e) => setCode(e.target.value)} />
          </label>
          <label>
            {t('review.nodePath')}
            <input value={path} onChange={(e) => setPath(e.target.value)} />
          </label>
        </>
      )}
      <label>
        {isCompetency ? t('review.statement') : t('review.lessonTitle')}
        <textarea value={statement} onChange={(e) => setStatement(e.target.value)} rows={3} required />
      </label>
      <button type="submit">{t('common.save')}</button>
      <button type="button" onClick={onCancel}>
        {t('common.cancel')}
      </button>
    </form>
  );
}
