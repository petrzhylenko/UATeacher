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
});
