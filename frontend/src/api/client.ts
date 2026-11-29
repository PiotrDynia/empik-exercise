/** Error from the backend, carrying the RFC 7807 problem `code` (e.g. NOT_FOUND) when present. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string | undefined
  readonly body: unknown

  constructor(status: number, code: string | undefined, message: string, body: unknown) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.body = body
  }
}

export type QueryParams = Record<string, string | number | boolean | null | undefined>

/** Builds `path?query`, skipping empty values. */
export function withQuery(path: string, params?: QueryParams): string {
  const query = new URLSearchParams()
  for (const [key, value] of Object.entries(params ?? {})) {
    if (value !== undefined && value !== null && value !== '') query.set(key, String(value))
  }
  const qs = query.toString()
  return qs ? `${path}?${qs}` : path
}

export async function apiGet<T>(path: string, params?: QueryParams, signal?: AbortSignal): Promise<T> {
  const res = await fetch(withQuery(path, params), { headers: { Accept: 'application/json' }, signal })
  return parseResponse<T>(res)
}

/** A response's body and status (e.g. 201 vs 200 for "created" vs "already existed"). */
export type ApiResult<T> = { data: T; status: number }

export async function apiSend<T>(
  method: 'POST' | 'PUT',
  path: string,
  body: unknown,
  headers?: Record<string, string>,
): Promise<ApiResult<T>> {
  const res = await fetch(path, {
    method,
    headers: { Accept: 'application/json', 'Content-Type': 'application/json', ...headers },
    body: JSON.stringify(body),
  })
  const data = await parseResponse<T>(res)
  return { data, status: res.status }
}

async function parseResponse<T>(res: Response): Promise<T> {
  const text = await res.text()
  const body: unknown = text ? JSON.parse(text) : undefined
  if (!res.ok) {
    const problem = (body ?? {}) as { code?: string; detail?: string; title?: string }
    throw new ApiError(res.status, problem.code, problem.detail ?? problem.title ?? `HTTP ${res.status}`, body)
  }
  return body as T
}
