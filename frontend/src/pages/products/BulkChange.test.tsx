import { afterEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import type { BulkJob, ProductListItem } from '../../api/types'
import { json, mockApi, requestsTo } from '../../test/mockApi'
import { renderApp } from '../../test/renderApp'

const product = (id: number, name: string): ProductListItem => ({
  id,
  name,
  ean: `590000000${String(id).padStart(4, '0')}`,
  categoryId: 3,
  categoryPath: 'Książki > Literatura',
  status: 'DRAFT',
  requiredFilled: 0,
  requiredTotal: 1,
  updatedAt: '2026-11-28T20:33:00Z',
})

const job: BulkJob = {
  id: 9,
  status: 'RUNNING',
  attributeId: 2,
  attributeName: 'Wydawnictwo',
  operation: 'SET',
  values: [55],
  dictionaryEntries: [{ id: 55, value: 'Znak' }],
  selection: { type: 'FILTER', filter: { categoryId: 3, status: 'DRAFT' } },
  total: 1200,
  processed: 500,
  updated: 450,
  unchanged: 30,
  skipped: 20,
  failed: 0,
  reasons: {},
  error: null,
  createdAt: '2026-11-29T10:00:00Z',
  startedAt: '2026-11-29T10:00:01Z',
  finishedAt: null,
}

function api(jobResponses: BulkJob[] = [job]) {
  let jobCalls = 0
  return mockApi({
    '/actuator/health': () => ({ status: 'UP' }),
    '/api/products': () => ({
      items: [product(1, 'Lalka'), product(2, 'Faraon')],
      page: 0,
      size: 50,
      total: 48213,
      totalPages: 965,
    }),
    '/api/categories/tree': () => [{ id: 1, name: 'Książki', children: [{ id: 3, name: 'Literatura', children: [] }] }],
    '/api/categories/:id/attributes': () => ({
      categoryId: 3,
      path: 'Książki > Literatura',
      requiredCount: 0,
      attributes: [
        { id: 2, code: 'wydawnictwo', name: 'Wydawnictwo', type: 'DICTIONARY', multiValued: false, required: true,
          inherited: true, definedInCategoryId: 1, definedInCategoryName: 'Książki' },
      ],
    }),
    '/api/attributes': () => [
      { id: 1, code: 'kolor_okladki', name: 'Kolor okładki', type: 'TEXT', multiValued: false },
      { id: 2, code: 'wydawnictwo', name: 'Wydawnictwo', type: 'DICTIONARY', multiValued: false },
    ],
    '/api/attributes/:id/dictionary-entries': () => ({ items: [], hasMore: false }),
    '/api/bulk-jobs': (_url, request) => (request.method === 'POST' ? json(202, job) : [job]),
    '/api/bulk-jobs/:id': () => jobResponses[Math.min(jobCalls++, jobResponses.length - 1)],
    '/api/bulk-jobs/:id/items': () => ({
      items: [
        { productId: 7, name: 'Laptop', ean: '5900000000024', categoryPath: 'Elektronika', status: 'SKIPPED',
          reason: 'NOT_APPLICABLE' },
      ],
      page: 0,
      size: 25,
      total: 1,
      totalPages: 1,
    }),
  })
}

describe('bulk change', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('changes ticked products and opens the job page', async () => {
    const fetchMock = api()
    const router = renderApp('/products')
    await screen.findByText('Lalka')

    fireEvent.click(screen.getByRole('checkbox', { name: 'Zaznacz: Lalka' }))
    fireEvent.click(screen.getByRole('checkbox', { name: 'Zaznacz: Faraon' }))
    expect(screen.getByText('Zaznaczono 2 produkty.')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Zmień atrybut…' }))
    const dialog = within(await screen.findByRole('dialog'))
    fireEvent.click(dialog.getByLabelText('Atrybut', { selector: 'input' }))
    fireEvent.click(await dialog.findByRole('option', { name: 'Kolor okładki' }))
    fireEvent.change(dialog.getByLabelText('Nowa wartość'), { target: { value: ' czerwony ' } })
    fireEvent.click(dialog.getByRole('button', { name: 'Zmień w 2 produktach' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/jobs/9'))
    expect(requestsTo(fetchMock, 'POST', '/api/bulk-jobs')[0]!.body).toEqual({
      selection: { type: 'IDS', ids: [1, 2] },
      attributeId: 1,
      operation: 'SET',
      values: ['czerwony'],
    })
  })

  it('"select all matching" sends the filters, not ids', async () => {
    const fetchMock = api()
    renderApp('/products?category=3&status=DRAFT')
    await screen.findByText('Lalka')

    fireEvent.click(screen.getByRole('checkbox', { name: 'Zaznacz produkty na tej stronie' }))
    fireEvent.click(screen.getByRole('button', { name: /Zaznacz wszystkie pasujące do filtrów \(48\s213\)/ }))
    expect(screen.getByText(/Zaznaczono wszystkie produkty pasujące do filtrów/)).toBeInTheDocument()
    expect(screen.getByRole('checkbox', { name: 'Zaznacz: Lalka' })).toBeDisabled()

    fireEvent.click(screen.getByRole('button', { name: 'Zmień atrybut…' }))
    const dialog = within(await screen.findByRole('dialog'))
    // The filtered category's attributes come first.
    fireEvent.click(dialog.getByLabelText('Atrybut', { selector: 'input' }))
    expect(await dialog.findByText('Atrybuty wybranej kategorii')).toBeInTheDocument()
    fireEvent.click(dialog.getByRole('option', { name: 'Wydawnictwo' }))
    fireEvent.click(dialog.getByRole('radio', { name: 'Wyczyść wartość' }))
    expect(dialog.getByText(/wyczyszczenie atrybutu wymaganego w aktywnym produkcie/)).toBeInTheDocument()
    fireEvent.click(dialog.getByRole('button', { name: /Zmień w 48\s213 produktach/ }))

    await waitFor(() => expect(requestsTo(fetchMock, 'POST', '/api/bulk-jobs')).toHaveLength(1))
    expect(requestsTo(fetchMock, 'POST', '/api/bulk-jobs')[0]!.body).toEqual({
      selection: { type: 'FILTER', filter: { categoryId: 3, status: 'DRAFT' } },
      attributeId: 2,
      operation: 'CLEAR',
      values: [],
    })
  })

  it('a selection is cleared when the filters change', async () => {
    api()
    renderApp('/products')
    await screen.findByText('Lalka')

    fireEvent.click(screen.getByRole('checkbox', { name: 'Zaznacz: Lalka' }))
    expect(screen.getByText('Zaznaczono 1 produkt.')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('radio', { name: 'Draft' }))

    await waitFor(() => expect(screen.queryByText(/Zaznaczono/)).not.toBeInTheDocument())
    expect(screen.getByRole('checkbox', { name: 'Zaznacz: Lalka' })).not.toBeChecked()
  })

  it('the job page follows progress until done, then shows the report', async () => {
    const done: BulkJob = {
      ...job,
      status: 'DONE',
      processed: 1200,
      updated: 1100,
      skipped: 70,
      reasons: { NOT_APPLICABLE: 70 },
      finishedAt: '2026-11-29T10:00:30Z',
    }
    api([job, done])
    renderApp('/jobs/9')

    expect(await screen.findByText('Ustaw „Wydawnictwo” = Znak')).toBeInTheDocument()
    expect(screen.getByText('W trakcie')).toBeInTheDocument()
    expect(screen.getByText('500 z 1200 (41%)')).toBeInTheDocument()
    expect(await screen.findByText(/Produkty pasujące do filtrów — kategoria: Książki > Literatura, status: Draft/)).toBeInTheDocument()

    // Polled every second while running.
    expect(await screen.findByText('Zakończona', {}, { timeout: 3000 })).toBeInTheDocument()
    expect(screen.getByText('1200 z 1200 (100%)')).toBeInTheDocument()
    expect(screen.getByText(/kategoria produktu nie ma tego atrybutu/, { selector: 'p' })).toBeInTheDocument()
    const row = screen.getByRole('link', { name: 'Laptop' }).closest('tr')!
    expect(within(row).getByText('kategoria produktu nie ma tego atrybutu')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Laptop' })).toHaveAttribute('href', '/products/7')
  })
})
