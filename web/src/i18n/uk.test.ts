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
      'INTERNAL_ERROR',
    ];
    for (const c of codes) expect(uk.errors).toHaveProperty(c);
    for (const s of ['UPLOADED', 'PROCESSING', 'EXTRACTED', 'IN_REVIEW', 'ACTIVE', 'SUPERSEDED', 'FAILED']) {
      expect(uk.versionStatus).toHaveProperty(s);
    }
  });
});
