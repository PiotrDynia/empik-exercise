import { vi } from 'vitest'

type Handler = (url: URL) => unknown

/**
 * Replaces `fetch` with a router over API paths. Patterns may contain `:param` segments, e.g.
 * `/api/dictionary-entries/:id`. Unmatched paths answer 404 (problem details), so a test fails
 * loudly instead of hanging on a request nobody expected.
 */
export function mockApi(handlers: Record<string, Handler>) {
  const routes = Object.entries(handlers).map(([pattern, handler]) => ({
    regex: new RegExp(`^${pattern.replace(/:[^/]+/g, '[^/]+')}$`),
    handler,
  }))

  const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = new URL(String(input), 'http://localhost')
    const route = routes.find((r) => r.regex.test(url.pathname))
    if (!route) {
      return new Response(JSON.stringify({ status: 404, code: 'NOT_FOUND' }), { status: 404 })
    }
    const result = route.handler(url)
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
