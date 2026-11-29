import { vi } from 'vitest'

/** The request as a handler sees it: method, headers and the parsed JSON body. */
export type MockRequest = { method: string; headers: Record<string, string>; body: unknown }
type Handler = (url: URL, request: MockRequest) => unknown

/**
 * Replaces `fetch` with a router over API paths. Patterns may contain `:param` segments, e.g.
 * `/api/dictionary-entries/:id`. Unmatched paths answer 404 (problem details), so a test fails
 * loudly instead of hanging on a request nobody expected. A handler may return a `Response` to
 * control the status (e.g. 409, 422).
 */
export function mockApi(handlers: Record<string, Handler>) {
  const routes = Object.entries(handlers).map(([pattern, handler]) => ({
    regex: new RegExp(`^${pattern.replace(/:[^/]+/g, '[^/]+')}$`),
    handler,
  }))

  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), 'http://localhost')
    const route = routes.find((r) => r.regex.test(url.pathname))
    if (!route) {
      return new Response(JSON.stringify({ status: 404, code: 'NOT_FOUND' }), { status: 404 })
    }
    const result = route.handler(url, {
      method: init?.method ?? 'GET',
      headers: (init?.headers ?? {}) as Record<string, string>,
      body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined,
    })
    return result instanceof Response ? result : new Response(JSON.stringify(result))
  })

  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

/** URLs of all calls to the given API path, for asserting the query parameters sent. */
export function callsTo(fetchMock: ReturnType<typeof mockApi>, path: string): URL[] {
  return fetchMock.mock.calls
    .map(([input]) => new URL(String(input), 'http://localhost'))
    .filter((url) => url.pathname === path)
}

/** A JSON response with the given status, e.g. `json(409, problem)`. */
export function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

/** Calls to an API path with a given method, with their parsed request. */
export function requestsTo(fetchMock: ReturnType<typeof mockApi>, method: string, path: string) {
  return fetchMock.mock.calls
    .filter(([input, init]) => new URL(String(input), 'http://localhost').pathname === path && (init?.method ?? 'GET') === method)
    .map(([, init]) => ({
      headers: (init?.headers ?? {}) as Record<string, string>,
      body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined,
    }))
}
