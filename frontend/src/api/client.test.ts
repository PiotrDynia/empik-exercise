import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, apiGet, NETWORK_ERROR } from './client'

function respond(body: string, status: number) {
  vi.stubGlobal('fetch', vi.fn(async () => new Response(body, { status })))
}

async function failure(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise
  } catch (e) {
    return e as ApiError
  }
  throw new Error('expected a failure')
}

describe('api client', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('turns problem details into an ApiError with the code', async () => {
    respond(JSON.stringify({ status: 404, code: 'NOT_FOUND', detail: 'Product 7 not found' }), 404)

    const error = await failure(apiGet('/api/products/7'))

    expect(error).toBeInstanceOf(ApiError)
    expect([error.status, error.code, error.message]).toEqual([404, 'NOT_FOUND', 'Product 7 not found'])
  })

  it('reports an unreachable server as status 0, not a TypeError', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => Promise.reject(new TypeError('Failed to fetch'))))

    const error = await failure(apiGet('/api/products'))

    expect([error.status, error.code]).toEqual([NETWORK_ERROR, 'NETWORK_ERROR'])
  })

  it("survives a proxy's HTML error page", async () => {
    respond('<html><body>502 Bad Gateway</body></html>', 502)

    const error = await failure(apiGet('/api/products'))

    expect(error).toBeInstanceOf(ApiError)
    expect(error.status).toBe(502)
  })

  it('lets a cancelled request stay a cancellation', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => Promise.reject(new DOMException('aborted', 'AbortError'))))

    await expect(apiGet('/api/products')).rejects.toMatchObject({ name: 'AbortError' })
  })
})
