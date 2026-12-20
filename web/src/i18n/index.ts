import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import { uk } from './uk';

void i18n.use(initReactI18next).init({
  lng: 'uk',
  fallbackLng: 'uk',
  resources: { uk: { translation: uk } },
  interpolation: { escapeValue: false },
});

export default i18n;

/** Translates a backend problem code, falling back to the generic message. */
export function errorText(code: string): string {
  const key = `errors.${code}`;
  return i18n.exists(key) ? i18n.t(key) : i18n.t('errors.INTERNAL_ERROR');
}
