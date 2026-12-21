import createClient, { type Middleware } from 'openapi-fetch';
import type { components, paths } from './schema';
import type { components as studentComponents, paths as studentPaths } from './student-schema';

export type Schemas = components['schemas'];
export type StudentSchemas = studentComponents['schemas'];

/** Problem response of the backend (ARCH-06 §3.5). `code` is translated with i18n key `errors.<code>`. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly errors: Schemas['FieldViolation'][];

  constructor(status: number, code: string, errors: Schemas['FieldViolation'][] = []) {
    super(code);
    this.status = status;
    this.code = code;
    this.errors = errors;
  }
}

/** Server URL of contracts/openapi/parent-api.yaml. */
export const P = '/api/parent';
/** Server URL of contracts/openapi/student-api.yaml. */
export const S = '/api/student';

const UNSAFE = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

/** The CSRF token the server keeps in the `XSRF-TOKEN` cookie (ARCH-06 §4.1). */
export function xsrfToken(): string | undefined {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]*)/);
  return match ? decodeURIComponent(match[1]!) : undefined;
}

/** Echoes the CSRF cookie on unsafe requests; reports a lost session so the app can show the login page. */
const session: Middleware = {
  onRequest({ request }) {
    const token = xsrfToken();
    if (token && UNSAFE.has(request.method)) request.headers.set('X-XSRF-TOKEN', token);
    return request;
  },
  onResponse({ response, request }) {
    if (response.status === 401 && !new URL(request.url).pathname.includes('/auth/'))
      window.dispatchEvent(new Event(SESSION_LOST));
    return response;
  },
};

/** Fired when an API call answers 401 outside the login steps. */
export const SESSION_LOST = 'uat:session-lost';

/**
 * Typed clients generated from the OpenAPI contracts (D-99): paths, parameters and bodies are checked by the
 * compiler. `fetch` is looked up per request so tests can stub it.
 */
export const client = createClient<paths>({
  baseUrl: new URL(P, window.location.origin).toString(),
  fetch: (request) => globalThis.fetch(request),
});
client.use(session);

export const studentClient = createClient<studentPaths>({
  baseUrl: new URL(S, window.location.origin).toString(),
  fetch: (request) => globalThis.fetch(request),
});
studentClient.use(session);

/** Resolves to the response data, or throws {@link ApiError} with the problem's code. */
export async function call<D>(
  request: Promise<{ data?: D; error?: unknown; response: Response }>,
): Promise<D> {
  const { data, error, response } = await request;
  if (!response.ok) {
    const problem = (typeof error === 'object' && error !== null ? error : {}) as Partial<Schemas['Problem']>;
    throw new ApiError(response.status, problem.code ?? 'INTERNAL_ERROR', problem.errors ?? []);
  }
  return data as D;
}

/** Multipart bodies: every set field becomes a form part. */
export function formData(body: object): FormData {
  const form = new FormData();
  for (const [k, v] of Object.entries(body)) {
    if (v === undefined || v === null || v === '') continue;
    form.append(k, v instanceof Blob ? v : String(v));
  }
  return form;
}
