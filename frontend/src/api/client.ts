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

/** Status of an ApiError when the server could not be reached at all (offline, DNS, CORS...). */
export const NETWORK_ERROR = 0

export async function apiGet<T>(path: string, params?: QueryParams, signal?: AbortSignal): Promise<T> {
  const res = await send(withQuery(path, params), { headers: { Accept: 'application/json' }, signal })
  return parseResponse<T>(res)
}

/** fetch() rejects only when there is no response; that becomes an ApiError too (status 0). */
async function send(url: string, init: RequestInit): Promise<Response> {
  try {
    return await fetch(url, init)
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e // query cancelled: not an error
    throw new ApiError(NETWORK_ERROR, 'NETWORK_ERROR', e instanceof Error ? e.message : 'Network error', undefined)
  }
}

/** A response's body and status (e.g. 201 vs 200 for "created" vs "already existed"). */
export type ApiResult<T> = { data: T; status: number }

export async function apiSend<T>(
  method: 'POST' | 'PUT',
  path: string,
  body: unknown,
  headers?: Record<string, string>,
): Promise<ApiResult<T>> {
  const res = await send(path, {
    method,
    headers: { Accept: 'application/json', 'Content-Type': 'application/json', ...headers },
    body: JSON.stringify(body),
  })
  const data = await parseResponse<T>(res)
  return { data, status: res.status }
}

async function parseResponse<T>(res: Response): Promise<T> {
  const text = await res.text()
  let body: unknown
  try {
    body = text ? JSON.parse(text) : undefined
  } catch {
    // Not JSON, e.g. the proxy's HTML "502 Bad Gateway" page while the backend restarts.
    if (!res.ok) throw new ApiError(res.status, undefined, `HTTP ${res.status}`, text)
    throw new ApiError(res.status, 'INVALID_RESPONSE', 'Response is not JSON', text)
  }
  if (!res.ok) {
    const problem = (body ?? {}) as { code?: string; detail?: string; title?: string }
    throw new ApiError(res.status, problem.code, problem.detail ?? problem.title ?? `HTTP ${res.status}`, body)
  }
  return body as T
}
