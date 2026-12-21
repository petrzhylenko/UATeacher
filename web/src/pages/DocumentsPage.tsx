import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { call, client } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';
import { UploadForm } from './UploadForm';

const BUSY = new Set(['UPLOADED', 'PROCESSING']);

export function DocumentsPage() {
  const { t } = useTranslation();
  const docs = useLoad(() => call(client.GET('/documents')), []);
  const subjects = useLoad(() => call(client.GET('/subjects')), []);
  const [actionError, setActionError] = useState<unknown>();
  const { reload } = docs;
  const processing = docs.data?.some((d) => BUSY.has(d.latestVersion.status)) ?? false;

  useEffect(() => {
    if (!processing) return;
    const id = setInterval(() => void reload(), 3000);
    return () => clearInterval(id);
  }, [processing, reload]);

  const subjectName = (id?: string) => subjects.data?.find((s) => s.id === id)?.nameUk ?? '';
  return (
    <div>
      <h2>{t('documents.title')}</h2>
      <UploadForm subjects={subjects.data ?? []} onUploaded={() => void reload()} />
      <ErrorMessage error={docs.error ?? actionError} />
      {docs.data && docs.data.length === 0 && <p>{t('documents.empty')}</p>}
      <table className="list">
        <tbody>
          {docs.data?.map((d) => (
            <tr key={d.id}>
              <td>
                <strong>{d.title}</strong>
                <div className="muted">
                  {t(`docType.${d.docType}`)} · {subjectName(d.subjectId)}{' '}
                  {d.gradeFrom != null &&
                    (d.gradeTo && d.gradeTo !== d.gradeFrom
                      ? t('common.grades', { from: d.gradeFrom, to: d.gradeTo })
                      : t('common.grade', { grade: d.gradeFrom }))}
                </div>
              </td>
              <td>
                <span className={`badge st-${d.latestVersion.status.toLowerCase()}`}>
                  {t(`versionStatus.${d.latestVersion.status}`)}
                </span>
                {d.latestVersion.pageCount != null && (
                  <span className="muted">
                    {' '}
                    {t('documents.pagesCount', { count: d.latestVersion.pageCount })}
                  </span>
                )}
                {d.latestVersion.statusReason && (
                  <div className="muted">
                    {t(`statusReason.${d.latestVersion.statusReason}`, {
                      defaultValue: d.latestVersion.statusReason,
                    })}
                  </div>
                )}
              </td>
              <td>
                {!BUSY.has(d.latestVersion.status) && d.latestVersion.status !== 'FAILED' && (
                  <Link to={`/versions/${d.latestVersion.id}`}>{t('documents.open')}</Link>
                )}
                {d.latestVersion.status === 'FAILED' && (
                  <button
                    onClick={() =>
                      call(
                        client.POST('/document-versions/{id}/reprocess', {
                          params: { path: { id: d.latestVersion.id } },
                        }),
                      ).then(reload, setActionError)
                    }
                  >
                    {t('documents.reprocess')}
                  </button>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
