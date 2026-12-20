import { useTranslation } from 'react-i18next';
import { ApiError } from '../api/client';
import { errorText } from '../i18n';

export function ErrorMessage({ error }: { error: unknown }) {
  const { t } = useTranslation();
  if (!error) return null;
  const e = error instanceof ApiError ? error : new ApiError(0, 'INTERNAL_ERROR');
  return (
    <div className="error" role="alert">
      {errorText(e.code)}
      {e.errors.length > 0 && (
        <ul>
          {e.errors.map((f) => (
            <li key={f.field + f.code}>
              {f.field}: {t(`field.${f.code}`, { defaultValue: f.code })}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
