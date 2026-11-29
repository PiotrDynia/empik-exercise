import { afterEach, describe, expect, it, vi } from 'vitest'
import { screen } from '@testing-library/react'
import { mockApi } from './test/mockApi'
import { renderApp } from './test/renderApp'

const emptyCatalog = {
  '/api/products': () => ({ items: [], page: 0, size: 50, total: 0, totalPages: 0 }),
  '/api/categories/tree': () => [],
  '/api/attributes': () => [],
}

describe('app shell', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('redirects / to the product list and shows backend health', async () => {
    mockApi({ ...emptyCatalog, '/actuator/health': () => ({ status: 'UP' }) })

    const router = renderApp('/')

    expect(await screen.findByRole('heading', { name: 'Produkty' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/products')
    expect(await screen.findByText('API działa')).toBeInTheDocument()
  })

  it('shows API as unavailable when the health check fails', async () => {
    mockApi({ ...emptyCatalog, '/actuator/health': () => new Response('', { status: 503 }) })

    renderApp('/products')

    expect(await screen.findByText('API niedostępne')).toBeInTheDocument()
  })

  it('renders a Polish not-found page for unknown paths', async () => {
    mockApi({ '/actuator/health': () => ({ status: 'UP' }) })

    renderApp('/nope')

    expect(await screen.findByRole('heading', { name: 'Nie znaleziono strony' })).toBeInTheDocument()
  })

  it.each(['/products/abc', '/products/0', '/jobs/-1'])('treats an invalid id in %s as not found', async (url) => {
    mockApi({ '/actuator/health': () => ({ status: 'UP' }) })

    renderApp(url)

    expect(await screen.findByRole('heading', { name: 'Nie znaleziono strony' })).toBeInTheDocument()
  })

  it('shows a missing product as not found at once (no retries on 404)', async () => {
    const fetchMock = mockApi({ ...emptyCatalog, '/actuator/health': () => ({ status: 'UP' }) })

    renderApp('/products/404')

    expect(await screen.findByText('Produkt nie istnieje.')).toBeInTheDocument()
    expect(fetchMock.mock.calls.filter(([url]) => String(url) === '/api/products/404')).toHaveLength(1)
  })

  it('shows the crash page instead of a blank screen when rendering fails', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {}) // React logs the caught error
    mockApi({
      ...emptyCatalog,
      '/actuator/health': () => ({ status: 'UP' }),
      // Data the UI can't handle (no attributes list): the edit page throws while rendering.
      '/api/products/:id': () => ({ id: 1, name: 'Lalka' }),
    })

    renderApp('/products/1')

    expect(await screen.findByText('Coś poszło nie tak')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Odśwież stronę' })).toBeInTheDocument()
    expect(screen.getByText('API działa')).toBeInTheDocument() // the header still works
  })
})
