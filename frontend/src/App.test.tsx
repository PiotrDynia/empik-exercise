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
})
