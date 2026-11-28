import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import { RouterProvider, createMemoryHistory } from '@tanstack/react-router'
import { AppProviders } from './AppProviders'
import { createQueryClient } from './queryClient'
import { createAppRouter } from './router'

function renderAt(path: string) {
  const router = createAppRouter(createMemoryHistory({ initialEntries: [path] }))
  render(
    <AppProviders queryClient={createQueryClient()}>
      <RouterProvider router={router} />
    </AppProviders>,
  )
  return router
}

describe('app shell', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('redirects / to the product list and shows backend health', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({ status: 'UP' }))))

    const router = renderAt('/')

    expect(await screen.findByRole('heading', { name: 'Produkty' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/products')
    expect(await screen.findByText('API działa')).toBeInTheDocument()
  })

  it('shows API as unavailable when the health check fails', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('', { status: 503 })))

    renderAt('/products')

    expect(await screen.findByText('API niedostępne')).toBeInTheDocument()
  })

  it('renders a Polish not-found page for unknown paths', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({ status: 'UP' }))))

    renderAt('/nope')

    expect(await screen.findByRole('heading', { name: 'Nie znaleziono strony' })).toBeInTheDocument()
  })
})
