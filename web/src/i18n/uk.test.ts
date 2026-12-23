import { uk } from './uk';

describe('Ukrainian strings', () => {
  it('cover every backend code the console can show', () => {
    const codes = [
      'NOT_FOUND',
      'VALIDATION_FAILED',
      'NOT_A_PDF',
      'DUPLICATE_DOCUMENT',
      'STALE_VERSION',
      'PENDING_PROPOSALS',
      'INVALID_STATE',
      'EXAM_VARIANT_PENDING',
      'HINTS_NOT_ALLOWED',
      'HINT_LIMIT_REACHED',
      'HINT_UNAVAILABLE',
      'VERSION_NOT_VALID',
      'CURRICULUM_VERSION_IMMUTABLE',
      'DAG_CYCLE',
      'ONBOARDING_NOT_AVAILABLE',
      'ONBOARDING_NOT_IN_PROGRESS',
      'ONBOARDING_STEPS_INVALID',
      'USERNAME_TAKEN',
      'PRECONDITION_REQUIRED',
      'INVALID_CREDENTIALS',
      'INVALID_TOTP',
      'LOGIN_LOCKED',
      'CSRF_INVALID',
      'TRANSITION_NOT_ALLOWED',
      'TRANSITION_FORBIDDEN',
      'NO_ACTIVE_RUBRIC',
      'DIAGNOSTIC_NOTHING_TO_ASSESS',
      'ENROLLMENT_NOT_PENDING',
      'CURRICULUM_VERSION_NOT_ACTIVE',
      'TELEGRAM_NOT_CONFIGURED',
      'INTERNAL_ERROR',
    ];
    for (const c of codes) expect(uk.errors).toHaveProperty(c);
    for (const s of ['UPLOADED', 'PROCESSING', 'EXTRACTED', 'IN_REVIEW', 'ACTIVE', 'SUPERSEDED', 'FAILED']) {
      expect(uk.versionStatus).toHaveProperty(s);
    }
    for (const c of [
      'GENERATION_INVALID',
      'NO_ACTIVE_RUBRIC',
      'AI_UNAVAILABLE',
      'AI_REFUSED',
      'AI_ERROR',
      'INTERRUPTED',
      'STORE_FAILED',
    ])
      expect(uk.tasks.generationError).toHaveProperty(c);
  });

  it('have every literal key the screens use', () => {
    const sources = import.meta.glob<string>(['../**/*.tsx', '!../**/*.test.tsx'], {
      query: '?raw',
      import: 'default',
      eager: true,
    });
    const has = (key: string) => {
      let node: unknown = uk;
      for (const part of key.split('.')) {
        if (typeof node !== 'object' || node === null || !(part in node)) return false;
        node = (node as Record<string, unknown>)[part];
      }
      return true;
    };
    const missing: string[] = [];
    for (const [file, text] of Object.entries(sources)) {
      for (const m of text.matchAll(/\bt\(\s*'([a-zA-Z0-9_.]+)'/g)) {
        const key = m[1] ?? '';
        if (!has(key) && !has(`${key}_one`)) missing.push(`${file}: ${key}`);
      }
    }
    expect(Object.keys(sources).length).toBeGreaterThan(10);
    expect(missing).toEqual([]);
  });
});
