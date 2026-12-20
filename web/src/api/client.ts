/** Problem response of the backend (ARCH-06 §3.5). `code` is translated with i18n key `errors.<code>`. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly errors: { field: string; code: string; params?: Record<string, unknown> }[];

  constructor(status: number, code: string, errors: ApiError['errors'] = []) {
    super(code);
    this.status = status;
    this.code = code;
    this.errors = errors;
  }
}

async function request<T>(method: string, url: string, body?: unknown): Promise<T> {
  const init: RequestInit = { method, headers: { Accept: 'application/json' } };
  if (body instanceof FormData) {
    init.body = body;
  } else if (body !== undefined) {
    init.body = JSON.stringify(body);
    init.headers = { ...init.headers, 'Content-Type': 'application/json' };
  }
  const res = await fetch(url, init);
  if (!res.ok) {
    let code = 'INTERNAL_ERROR';
    let errors: ApiError['errors'] = [];
    try {
      const problem = await res.json();
      code = problem.code ?? code;
      errors = problem.errors ?? [];
    } catch {
      // not a problem response
    }
    throw new ApiError(res.status, code, errors);
  }
  if (res.status === 204 || res.headers.get('Content-Length') === '0') return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const api = {
  get: <T>(url: string) => request<T>('GET', url),
  post: <T>(url: string, body?: unknown) => request<T>('POST', url, body),
  patch: <T>(url: string, body?: unknown) => request<T>('PATCH', url, body),
  del: <T>(url: string) => request<T>('DELETE', url),
};

export const P = '/api/parent';
