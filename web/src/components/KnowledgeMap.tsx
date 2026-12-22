import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { Schemas } from '../api/client';
import { ErrorMessage } from './ErrorMessage';
import { useLoad } from './useLoad';

type MapResponse = Schemas['KnowledgeMapResponse'];
type Cell = Schemas['KnowledgeMapCell'];
type Mastery = Schemas['CompetencyMasteryResponse'];

/**
 * The knowledge map (S-06.6), shared by the parent console and the student app: one square per competency, grouped by
 * subject and curriculum node, coloured by level; a square opens the detail with the reasons and the evidence.
 */
export function KnowledgeMap({
  loadMap,
  loadMastery,
  scope,
}: {
  loadMap: () => Promise<MapResponse>;
  loadMastery: (competencyId: string) => Promise<Mastery>;
  scope: string;
}) {
  const { t } = useTranslation();
  const map = useLoad(loadMap, [scope]);
  const [selected, setSelected] = useState<string>();
  if (map.error) return <ErrorMessage error={map.error} />;
  if (!map.data) return <p>{t('common.loading')}</p>;
  if (map.data.cells.length === 0) return <p className="muted">{t('knowledge.empty')}</p>;

  const subjects = new Map<string, { name: string; nodes: Map<string, { title: string; cells: Cell[] }> }>();
  for (const c of map.data.cells) {
    const s = subjects.get(c.subjectId) ?? { name: c.subjectName, nodes: new Map() };
    const n = s.nodes.get(c.nodeId) ?? { title: c.nodeTitle, cells: [] };
    n.cells.push(c);
    s.nodes.set(c.nodeId, n);
    subjects.set(c.subjectId, s);
  }
  return (
    <div className="knowledge">
      <Legend />
      {[...subjects.entries()].map(([id, s]) => (
        <section key={id}>
          <h3>{s.name}</h3>
          {[...s.nodes.entries()].map(([nodeId, n]) => (
            <div key={nodeId} className="knowledge-node">
              <span className="node-title">{n.title}</span>
              <div className="cells" role="list">
                {n.cells.map((c) => (
                  <button
                    key={c.competencyId}
                    type="button"
                    role="listitem"
                    className={`cell level-${c.level}${c.decaying ? ' decaying' : ''}${selected === c.competencyId ? ' selected' : ''}`}
                    title={`${c.code}: ${c.statement} — ${t(`masteryLevel.${c.level}`)}`}
                    aria-label={`${c.code} ${t(`masteryLevel.${c.level}`)}`}
                    onClick={() => setSelected(c.competencyId)}
                  />
                ))}
              </div>
            </div>
          ))}
        </section>
      ))}
      {selected && (
        <MasteryDetail
          key={selected}
          load={() => loadMastery(selected)}
          onClose={() => setSelected(undefined)}
        />
      )}
    </div>
  );
}

function Legend() {
  const { t } = useTranslation();
  return (
    <p className="legend">
      {(['NOT_ASSESSED', 'GAP', 'DEVELOPING', 'PROFICIENT', 'MASTERED'] as const).map((l) => (
        <span key={l}>
          <span className={`cell level-${l}`} aria-hidden /> {t(`masteryLevel.${l}`)}
        </span>
      ))}
      <span>
        <span className="cell level-PROFICIENT decaying" aria-hidden /> {t('knowledge.decaying')}
      </span>
    </p>
  );
}

const pct = (v?: number | null) => (v === null || v === undefined ? '—' : `${Math.round(Number(v) * 100)}%`);

function MasteryDetail({ load, onClose }: { load: () => Promise<Mastery>; onClose: () => void }) {
  const { t } = useTranslation();
  const { data, error } = useLoad(load, []);
  return (
    <aside className="mastery-detail" aria-label={t('knowledge.detail')}>
      <button type="button" className="close" onClick={onClose} aria-label={t('common.close')}>
        ×
      </button>
      {error ? <ErrorMessage error={error} /> : null}
      {!data && !error && <p>{t('common.loading')}</p>}
      {data && (
        <>
          <h4>
            {data.code} · {t(`masteryLevel.${data.level}`)}
            {data.decaying && <> · {t('knowledge.decaying')}</>}
          </h4>
          <p>{data.statement}</p>
          <p className="muted">
            {t('knowledge.numbers', {
              score: pct(data.masteryScore),
              confidence: pct(data.confidence),
              successes: data.successCount,
              days: data.distinctSuccessDays,
            })}
          </p>
          {data.reasons.length > 0 && (
            <>
              <h5>{t('knowledge.whyNotNext')}</h5>
              <ul>
                {data.reasons.map((r) => (
                  <li key={r.code}>
                    {t(`masteryReason.${r.code}`, {
                      current: fmt(r.code, r.current),
                      needed: fmt(r.code, r.needed),
                    })}
                  </li>
                ))}
              </ul>
            </>
          )}
          <h5>{t('knowledge.evidence')}</h5>
          {data.evidence.length === 0 ? (
            <p className="muted">{t('knowledge.noEvidence')}</p>
          ) : (
            <ul className="evidence">
              {data.evidence.map((e) => (
                <li key={e.evidenceId} className={e.status === 'REVOKED' ? 'revoked' : undefined}>
                  {new Date(e.observedAt).toLocaleDateString('uk-UA')} · {t(`evidenceSource.${e.sourceType}`)}{' '}
                  · {pct(e.score)}
                  {e.status === 'REVOKED' && <> · {t('knowledge.revoked')}</>}
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </aside>
  );
}

/** Scores and confidence as percentages, counts as numbers. */
function fmt(code: string, v: number) {
  return ['SCORE', 'CONFIDENCE', 'LATEST_EXAM'].includes(code) ? pct(v) : String(Number(v));
}
