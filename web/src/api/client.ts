import createClient from 'openapi-fetch';
import type { components, paths } from './schema';

export type Schemas = components['schemas'];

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

/**
 * Typed client generated from the OpenAPI contract (D-99): paths, parameters and bodies are checked by the
 * compiler. `fetch` is looked up per request so tests can stub it.
 */
export const client = createClient<paths>({
  baseUrl: new URL(P, window.location.origin).toString(),
  fetch: (request) => globalThis.fetch(request),
});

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
