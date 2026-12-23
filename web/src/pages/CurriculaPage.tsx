import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate } from 'react-router';
import { call, client, type Schemas } from '../api/client';
import type { CurriculumSummary } from '../api/types';
import { ErrorMessage } from '../components/ErrorMessage';
import { useAction } from '../components/useAction';
import { useLoad } from '../components/useLoad';
import { PendingEnrollments } from './PendingEnrollments';

type Kind = Schemas['CurriculumKind'];
const KINDS: Kind[] = ['STANDARD_PROGRAM', 'MODEL_PROGRAM', 'SUBJECT_PROGRAM'];

/** Curricula of the household and the shared catalog; new curricula and editions (S-03.1, D-98). */
export function CurriculaPage() {
  const { t } = useTranslation();
  const { data, error, reload } = useLoad(() => call(client.GET('/curricula')), []);
  return (
    <div>
      <h2>{t('curricula.title')}</h2>
      <PendingEnrollments />
      <ErrorMessage error={error} />
      <NewCurriculumForm />
      {data && data.length === 0 && <p>{t('curricula.empty')}</p>}
      {data?.map((c) => (
        <section key={c.id} className="card" data-testid="curriculum">
          <h3>
            {c.name} <span className="muted">{t(`curriculumKind.${c.kind}`)}</span>
            {c.shared && <span className="badge">{t('curricula.shared')}</span>}
          </h3>
          <ul>
            {c.versions.map((v) => (
              <li key={v.id}>
                <Link to={`/curriculum-versions/${v.id}`}>{v.editionLabel}</Link>{' '}
                <span className="badge">{t(`curriculumStatus.${v.status}`)}</span>{' '}
                <span className="muted">{t('curricula.competencies', { count: v.competencyCount })}</span>
              </li>
            ))}
          </ul>
          {!c.shared && <NewEditionForm curriculum={c} onCreated={reload} />}
        </section>
      ))}
    </div>
  );
}

function NewCurriculumForm() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { run, error, busy } = useAction();
  const [open, setOpen] = useState(false);
  const [name, setName] = useState('');
  const [kind, setKind] = useState<Kind>('SUBJECT_PROGRAM');
  const [authors, setAuthors] = useState('');
  const [issuer, setIssuer] = useState('');
  const [editionLabel, setEditionLabel] = useState('');
  if (!open) return <button onClick={() => setOpen(true)}>{t('curricula.newCurriculum')}</button>;
  return (
    <form
      className="card edit-form"
      onSubmit={async (e) => {
        e.preventDefault();
        let versionId: string | undefined;
        await run(async () => {
          const created = await call(
            client.POST('/curricula', {
              body: {
                name: name.trim(),
                kind,
                authors: authors.trim() || undefined,
                issuer: issuer.trim() || undefined,
              },
            }),
          );
          const version = await call(
            client.POST('/curricula/{id}/versions', {
              params: { path: { id: created.id } },
              body: { editionLabel: editionLabel.trim() },
            }),
          );
          versionId = version.id;
        });
        if (versionId) navigate(`/curriculum-versions/${versionId}`);
      }}
    >
      <label>
        {t('curricula.name')}
        <input required maxLength={300} value={name} onChange={(e) => setName(e.target.value)} />
      </label>
      <label>
        {t('curricula.kind')}
        <select value={kind} onChange={(e) => setKind(e.target.value as Kind)}>
          {KINDS.map((k) => (
            <option key={k} value={k}>
              {t(`curriculumKind.${k}`)}
            </option>
          ))}
        </select>
      </label>
      <div className="row">
        <label>
          {t('curricula.authors')}
          <input maxLength={300} value={authors} onChange={(e) => setAuthors(e.target.value)} />
        </label>
        <label>
          {t('curricula.issuer')}
          <input maxLength={300} value={issuer} onChange={(e) => setIssuer(e.target.value)} />
        </label>
      </div>
      <label>
        {t('curricula.editionLabel')}
        <input
          required
          maxLength={200}
          value={editionLabel}
          onChange={(e) => setEditionLabel(e.target.value)}
        />
      </label>
      <ErrorMessage error={error} />
      <button type="submit" disabled={busy}>
        {t('curricula.create')}
      </button>
      <button type="button" onClick={() => setOpen(false)}>
        {t('common.cancel')}
      </button>
    </form>
  );
}

function NewEditionForm(props: { curriculum: CurriculumSummary; onCreated: () => unknown }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { run, error, busy } = useAction(props.onCreated);
  const versions = props.curriculum.versions;
  const [open, setOpen] = useState(false);
  const [editionLabel, setEditionLabel] = useState('');
  // Copy the active edition by default: the usual way to change a curriculum in use (D-98).
  const [copyFrom, setCopyFrom] = useState(
    versions.find((v) => v.status === 'ACTIVE')?.id ?? versions[versions.length - 1]?.id ?? '',
  );
  if (!open)
    return (
      <button type="button" className="small" onClick={() => setOpen(true)}>
        {t('curricula.newEdition')}
      </button>
    );
  return (
    <form
      className="edit-form"
      onSubmit={async (e) => {
        e.preventDefault();
        let versionId: string | undefined;
        await run(async () => {
          versionId = (
            await call(
              client.POST('/curricula/{id}/versions', {
                params: { path: { id: props.curriculum.id } },
                body: { editionLabel: editionLabel.trim(), copyFromVersionId: copyFrom || undefined },
              }),
            )
          ).id;
        });
        if (versionId) navigate(`/curriculum-versions/${versionId}`);
      }}
    >
      <label>
        {t('curricula.editionLabel')}
        <input
          required
          maxLength={200}
          value={editionLabel}
          onChange={(e) => setEditionLabel(e.target.value)}
        />
      </label>
      <label>
        {t('curricula.copyFrom')}
        <select value={copyFrom} onChange={(e) => setCopyFrom(e.target.value)}>
          <option value="">{t('curricula.emptyEdition')}</option>
          {versions.map((v) => (
            <option key={v.id} value={v.id}>
              {v.editionLabel} ({t(`curriculumStatus.${v.status}`)})
            </option>
          ))}
        </select>
      </label>
      <ErrorMessage error={error} />
      <button type="submit" disabled={busy}>
        {t('curricula.create')}
      </button>
      <button type="button" onClick={() => setOpen(false)}>
        {t('common.cancel')}
      </button>
    </form>
  );
}
