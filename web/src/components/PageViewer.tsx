import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, P } from '../api/client';
import type { PageText } from '../api/types';
import { highlight } from './highlight';

interface Props {
  versionId: string;
  page: number;
  pageCount: number;
  quote?: string;
  onPage: (page: number) => void;
}

/** Page image next to the page text, with the proposal's quote highlighted (S-04.6). */
export function PageViewer({ versionId, page, pageCount, quote, onPage }: Props) {
  const { t } = useTranslation();
  const [zoom, setZoom] = useState(1);
  const [text, setText] = useState<PageText>();

  useEffect(() => {
    let alive = true;
    call(
      client.GET('/document-versions/{id}/pages/{n}/text', { params: { path: { id: versionId, n: page } } }),
    ).then(
      (p) => alive && setText(p),
      () => alive && setText(undefined),
    );
    return () => {
      alive = false;
    };
  }, [versionId, page]);

  const parts = text && quote ? highlight(text.text, quote) : null;
  return (
    <section className="viewer" aria-label={t('viewer.title', { page, total: pageCount })}>
      <div className="viewer-bar">
        <button onClick={() => onPage(page - 1)} disabled={page <= 1}>
          {t('viewer.prev')}
        </button>
        <span>{t('viewer.title', { page, total: pageCount })}</span>
        <button onClick={() => onPage(page + 1)} disabled={page >= pageCount}>
          {t('viewer.next')}
        </button>
        <button onClick={() => setZoom((z) => Math.max(0.5, z - 0.25))} aria-label={t('viewer.zoomOut')}>
          −
        </button>
        <button onClick={() => setZoom((z) => Math.min(3, z + 0.25))} aria-label={t('viewer.zoomIn')}>
          +
        </button>
      </div>
      <div className="viewer-image">
        <img
          src={`${P}/document-versions/${versionId}/pages/${page}`}
          alt={t('viewer.title', { page, total: pageCount })}
          style={{ width: `${zoom * 100}%` }}
        />
      </div>
      {text && (
        <details open className="viewer-text">
          <summary>
            {t('viewer.text')} ({t(`viewer.source.${text.source}`)})
          </summary>
          <pre>
            {parts ? (
              <>
                {parts.before}
                <mark>{parts.match}</mark>
                {parts.after}
              </>
            ) : (
              text.text
            )}
          </pre>
        </details>
      )}
    </section>
  );
}
