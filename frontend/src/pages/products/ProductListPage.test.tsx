import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import type { ProductListItem } from '../../api/types'
import { callsTo, mockApi } from '../../test/mockApi'
import { renderApp } from '../../test/renderApp'

const lalka: ProductListItem = {
  id: 1,
  name: 'Lalka',
  ean: '5901234123457',
  categoryId: 3,
  categoryPath: 'Książki > Literatura',
  status: 'ACTIVE',
  requiredFilled: 3,
  requiredTotal: 3,
  updatedAt: '2026-11-28T20:33:00Z',
}
const atlas: ProductListItem = {
  ...lalka,
  id: 2,
  name: 'Atlas świata',
  ean: '5909876543210',
  status: 'DRAFT',
  requiredFilled: 7,
  requiredTotal: 9,
}

function api(total = 2) {
  return mockApi({
    '/actuator/health': () => ({ status: 'UP' }),
    '/api/products': () => ({ items: [lalka, atlas], page: 0, size: 50, total, totalPages: Math.ceil(total / 50) }),
    '/api/categories/tree': () => [
      { id: 1, name: 'Książki', children: [{ id: 3, name: 'Literatura', children: [] }] },
    ],
    '/api/attributes': () => [{ id: 2, code: 'wydawnictwo', name: 'Wydawnictwo', type: 'DICTIONARY', multiValued: false }],
    '/api/attributes/:id/dictionary-entries': () => ({ items: [], hasMore: false }),
    '/api/dictionary-entries/:id': () => ({ id: 5, attributeId: 2, value: 'Znak' }),
  })
}

let fetchMock: ReturnType<typeof mockApi>

describe('product list', () => {
  beforeEach(() => {
    fetchMock = api()
  })
  afterEach(() => vi.unstubAllGlobals())

  it('renders products with path, Polish status, completeness and total', async () => {
    renderApp('/products')

    expect(await screen.findByText('Lalka')).toBeInTheDocument()
    const table = within(screen.getByRole('table'))
    expect(table.getByText('Atlas świata')).toBeInTheDocument()
    expect(table.getAllByText('Książki > Literatura')).toHaveLength(2)
    expect(table.getByText('Aktywny')).toBeInTheDocument()
    expect(table.getByText('Szkic')).toBeInTheDocument()
    expect(table.getByText('7/9')).toBeInTheDocument()
    expect(screen.getByText('Znaleziono 2 produkty')).toBeInTheDocument()
  })

  it('restores the view from the URL and sends the matching API request', async () => {
    renderApp('/products?status=DRAFT&category=3&entry=5&sort=name,asc&page=2')

    await screen.findByText('Lalka')
    const request = callsTo(fetchMock, '/api/products').at(-1)!
    expect(Object.fromEntries(request.searchParams)).toEqual({
      status: 'DRAFT',
      categoryId: '3',
      entryId: '5',
      sort: 'name,asc',
      page: '1', // URL page 2 = API page 1 (0-based)
      size: '50',
    })
    // Filter controls show the restored values, including labels fetched by id.
    expect(await screen.findByDisplayValue('Książki > Literatura')).toBeInTheDocument()
    expect(await screen.findByDisplayValue('Znak')).toBeInTheDocument()
    expect(screen.getByDisplayValue('Wydawnictwo')).toBeInTheDocument()
  })

  it('sorting by clicking a column header updates the URL', async () => {
    const router = renderApp('/products')
    await screen.findByText('Lalka')

    fireEvent.click(screen.getByRole('button', { name: /Nazwa/ }))
    await waitFor(() => expect(router.state.location.searchStr).toBe('?sort=name%2Casc'))

    fireEvent.click(screen.getByRole('button', { name: /Nazwa/ }))
    await waitFor(() => expect(router.state.location.searchStr).toBe('?sort=name%2Cdesc'))
  })

  it('changing a filter resets to the first page', async () => {
    const router = renderApp('/products?page=3')
    await screen.findByText('Lalka')

    fireEvent.click(screen.getByRole('radio', { name: 'Szkic' }))

    await waitFor(() => expect(router.state.location.searchStr).toBe('?status=DRAFT'))
  })

  it('searches after typing 3+ characters (debounced) and hints for shorter input', async () => {
    const router = renderApp('/products')
    await screen.findByText('Lalka')
    const input = screen.getByPlaceholderText('Nazwa lub EAN')

    fireEvent.change(input, { target: { value: 'la' } })
    expect(await screen.findByText('Wpisz co najmniej 3 znaki')).toBeInTheDocument()

    fireEvent.change(input, { target: { value: 'lampa' } })
    await waitFor(() => expect(router.state.location.searchStr).toBe('?q=lampa'), { timeout: 2000 })
    await waitFor(() => expect(callsTo(fetchMock, '/api/products').at(-1)!.searchParams.get('q')).toBe('lampa'))
  })

  it('shows an empty state', async () => {
    vi.unstubAllGlobals()
    mockApi({
      '/actuator/health': () => ({ status: 'UP' }),
      '/api/products': () => ({ items: [], page: 0, size: 50, total: 0, totalPages: 0 }),
      '/api/categories/tree': () => [],
      '/api/attributes': () => [],
    })

    renderApp('/products')

    expect(await screen.findByText('Brak produktów spełniających kryteria.')).toBeInTheDocument()
    expect(screen.getByText('Znaleziono 0 produktów')).toBeInTheDocument()
  })
})
