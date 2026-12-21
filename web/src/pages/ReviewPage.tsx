import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { call, client } from '../api/client';
import type { Completed, CompetencyPayload, LessonPayload, ProposalStatus } from '../api/types';
import { ErrorMessage } from '../components/ErrorMessage';
import { PageViewer } from '../components/PageViewer';
import { ProposalCard } from '../components/ProposalCard';
import { useLoad } from '../components/useLoad';

const BULK_THRESHOLD = 0.9;

export function ReviewPage() {
  const { versionId = '' } = useParams();
  const { t } = useTranslation();
  const status = useLoad(
    () => call(client.GET('/document-versions/{id}', { params: { path: { id: versionId } } })),
    [versionId],
  );
  const proposals = useLoad(
    () =>
      call(
        client.GET('/document-versions/{id}/proposals', {
          params: { path: { id: versionId }, query: { size: 500 } },
        }),
      ),
    [versionId],
  );
  const [filter, setFilter] = useState<ProposalStatus | 'ALL'>('ALL');
  const [selected, setSelected] = useState<string>();
  const [page, setPage] = useState(1);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>();
  const [notice, setNotice] = useState<string>();
  const [completed, setCompleted] = useState<Completed>();

  const v = status.data?.version;
  const processing = v?.status === 'UPLOADED' || v?.status === 'PROCESSING';
  const { reload: reloadStatus } = status;
  const { reload: reloadProposals } = proposals;
  useEffect(() => {
    if (!processing) return;
    const id = setInterval(() => {
      void reloadStatus();
      void reloadProposals();
    }, 3000);
    return () => clearInterval(id);
  }, [processing, reloadStatus, reloadProposals]);

  const run = async (action: () => Promise<unknown>) => {
    setBusy(true);
    setError(undefined);
    try {
      await action();
      await Promise.all([reloadStatus(), reloadProposals()]);
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  };

  const list = (proposals.data ?? []).filter((p) => filter === 'ALL' || p.status === filter);
  const current = proposals.data?.find((p) => p.id === selected);
  const counts = status.data?.proposalCounts;
  const reviewable = v?.status === 'EXTRACTED' || v?.status === 'IN_REVIEW';
  const run0 = status.data?.runs[0];
  const quote = current
    ? current.type === 'LEARNING_MATERIAL'
      ? (((current.editedPayload ?? current.payload) as LessonPayload).materials.find((m) => m.page === page)
          ?.quote ?? current.sourceQuote)
      : current.sourceQuote
    : undefined;

  return (
    <div className="review">
      <div className="review-list">
        <Link to="/">{t('common.back')}</Link>
        <h2>{t(`versionStatus.${v?.status ?? 'UPLOADED'}`)}</h2>
        <ErrorMessage error={status.error ?? proposals.error ?? error} />
        {notice && <p className="ok">{notice}</p>}
        {processing && (
          <p>
            {t('review.waiting')}{' '}
            {run0 && t('review.progress', { done: run0.chunksDone, total: run0.chunksTotal })}
          </p>
        )}
        {v?.statusReason && <p className="muted">{t(`statusReason.${v.statusReason}`)}</p>}
        {counts && (
          <p>
            {t('review.counts', {
              pending: counts.PENDING ?? 0,
              approved: (counts.APPROVED ?? 0) + (counts.EDITED ?? 0),
              rejected: counts.REJECTED,
              applied: counts.APPLIED,
            })}
          </p>
        )}
        {completed && (
          <p className="ok">
            {t('review.completed', { applied: completed.applied })}{' '}
            {completed.curriculumVersionId && (
              <Link to={`/curriculum-versions/${completed.curriculumVersionId}`}>
                {t('review.openCurriculum')}
              </Link>
            )}
            {completed.materialsCreated > 0 && (
              <Link to={`/materials?document=${versionId}`}>{t('review.openMaterials')}</Link>
            )}
          </p>
        )}
        {reviewable && (
          <div className="toolbar">
            <button
              disabled={busy}
              onClick={() =>
                run(async () => {
                  const r = await call(
                    client.POST('/document-versions/{id}/proposals/bulk-approve', {
                      params: { path: { id: versionId } },
                      body: { minConfidence: BULK_THRESHOLD },
                    }),
                  );
                  setNotice(t('review.bulkApproved', { count: r.approved }));
                })
              }
            >
              {t('review.bulkApprove', { percent: BULK_THRESHOLD * 100 })}
            </button>
            <button
              disabled={busy || (counts?.PENDING ?? 0) > 0}
              onClick={() =>
                run(async () =>
                  setCompleted(
                    await call(
                      client.POST('/document-versions/{id}/complete-review', {
                        params: { path: { id: versionId } },
                        body: {},
                      }),
                    ),
                  ),
                )
              }
            >
              {t('review.complete')}
            </button>
            {(counts?.PENDING ?? 0) > 0 && (
              <button
                disabled={busy}
                onClick={() =>
                  run(async () =>
                    setCompleted(
                      await call(
                        client.POST('/document-versions/{id}/complete-review', {
                          params: { path: { id: versionId } },
                          body: { rejectRemaining: true },
                        }),
                      ),
                    ),
                  )
                }
              >
                {t('review.completeRejectRest')}
              </button>
            )}
          </div>
        )}
        <div className="filters" role="tablist">
          {(['ALL', 'PENDING', 'APPROVED', 'EDITED', 'REJECTED', 'APPLIED'] as const).map((f) => (
            <button key={f} className={filter === f ? 'active' : ''} onClick={() => setFilter(f)}>
              {f === 'ALL' ? t('review.filterAll') : t(`proposalStatus.${f}`)}
            </button>
          ))}
        </div>
        {proposals.data && list.length === 0 && <p>{t('review.noProposals')}</p>}
        {list.map((p) => (
          <ProposalCard
            key={p.id}
            proposal={p}
            selected={p.id === selected}
            busy={busy}
            onSelect={() => {
              setSelected(p.id);
              setPage(p.sourcePage);
            }}
            onApprove={() =>
              run(() =>
                call(
                  client.POST('/proposals/{id}/approve', {
                    params: { path: { id: p.id } },
                    body: { version: p.version },
                  }),
                ),
              )
            }
            onReject={() =>
              run(() =>
                call(
                  client.POST('/proposals/{id}/reject', {
                    params: { path: { id: p.id } },
                    body: { version: p.version },
                  }),
                ),
              )
            }
            onEdit={(payload: CompetencyPayload | LessonPayload) =>
              run(() =>
                call(
                  client.POST('/proposals/{id}/edit', {
                    params: { path: { id: p.id } },
                    body: { version: p.version, payload },
                  }),
                ),
              )
            }
          />
        ))}
      </div>
      {v?.pageCount ? (
        <PageViewer
          versionId={versionId}
          page={page}
          pageCount={v.pageCount}
          quote={quote}
          onPage={setPage}
        />
      ) : null}
    </div>
  );
}
