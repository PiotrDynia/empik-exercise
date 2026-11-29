import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import type { EffectiveAttribute, ProductDetails } from '../../api/types'
import { json, mockApi, requestsTo, type MockRequest } from '../../test/mockApi'
import { renderApp } from '../../test/renderApp'

// Książki(1) > Literatura(7); Elektronika(10)
function attr(id: number, name: string, type: EffectiveAttribute['type'], extra: Partial<EffectiveAttribute> = {}) {
  return {
    id,
    code: `a${id}`,
    name,
    type,
    multiValued: false,
    required: false,
    inherited: true,
    definedInCategoryId: 1,
    definedInCategoryName: 'Książki',
    ...extra,
  } satisfies EffectiveAttribute
}
const AUTHOR = attr(1, 'Autor', 'TEXT', { required: true, multiValued: true })
const PUBLISHER = attr(2, 'Wydawnictwo', 'DICTIONARY', { required: true })
const PAGES = attr(3, 'Liczba stron', 'NUMBER', { inherited: false, definedInCategoryId: 7, definedInCategoryName: 'Literatura' })
const HARDCOVER = attr(4, 'Twarda oprawa', 'BOOLEAN', { required: true, inherited: false, definedInCategoryId: 7, definedInCategoryName: 'Literatura' })
const POWER = attr(10, 'Moc', 'NUMBER', { inherited: false, definedInCategoryId: 10, definedInCategoryName: 'Elektronika' })

const ATTRIBUTES_BY_CATEGORY: Record<string, EffectiveAttribute[]> = {
  '7': [AUTHOR, PUBLISHER, PAGES, HARDCOVER],
  '10': [POWER],
}
const PATHS: Record<string, string> = { '7': 'Książki > Literatura', '10': 'Elektronika' }

const lalka: ProductDetails = {
  id: 1,
  ean: '5901234123457',
  name: 'Lalka',
  categoryId: 7,
  categoryPath: 'Książki > Literatura',
  status: 'DRAFT',
  requiredFilled: 2,
  requiredTotal: 3,
  version: 3,
  createdAt: '2026-11-01T10:00:00Z',
  updatedAt: '2026-11-02T10:00:00Z',
  attributes: [
    { attributeId: 1, values: ['Bolesław Prus'] },
    { attributeId: 2, values: [55] },
    { attributeId: 3, values: [420.5] },
  ],
  dictionaryEntries: [{ id: 55, attributeId: 2, value: 'Znak' }],
}

type PutHandler = (request: MockRequest) => unknown

function api(onPut: PutHandler = (r) => ({ ...lalka, ...(r.body as object), version: lalka.version + 1 })) {
  return mockApi({
    '/actuator/health': () => ({ status: 'UP' }),
    '/api/products/:id': (_url, request) => (request.method === 'PUT' ? onPut(request) : lalka),
    '/api/products': () => ({ items: [], page: 0, size: 50, total: 0, totalPages: 0 }),
    '/api/categories/tree': () => [
      { id: 1, name: 'Książki', children: [{ id: 7, name: 'Literatura', children: [] }] },
      { id: 10, name: 'Elektronika', children: [] },
    ],
    '/api/categories/:id/attributes': (url) => {
      const id = url.pathname.split('/')[3]!
      const attributes = ATTRIBUTES_BY_CATEGORY[id] ?? []
      return { categoryId: Number(id), path: PATHS[id], requiredCount: attributes.filter((a) => a.required).length, attributes }
    },
    '/api/attributes': () => [AUTHOR, PUBLISHER, PAGES, HARDCOVER, POWER],
    '/api/attributes/:id/dictionary-entries': (_url, request) =>
      request.method === 'POST'
        ? json(201, { id: 77, attributeId: 2, value: 'Nowa Era' })
        : { items: [{ id: 55, attributeId: 2, value: 'Znak' }], hasMore: false },
  })
}

let fetchMock: ReturnType<typeof mockApi>

async function openEditPage() {
  renderApp('/products/1')
  await screen.findByText('Bolesław Prus')
}

describe('product form', () => {
  beforeEach(() => {
    fetchMock = api()
  })
  afterEach(() => vi.unstubAllGlobals())

  it('renders one input per attribute type, grouped by the defining category', async () => {
    await openEditPage()

    expect(screen.getByLabelText(/Nazwa/)).toHaveValue('Lalka')
    expect(screen.getByText('Z kategorii: Książki')).toBeInTheDocument()
    expect(screen.getByText('Atrybuty tej kategorii')).toBeInTheDocument()
    expect(screen.getByText('Bolesław Prus')).toBeInTheDocument() // multi-valued text: a tag
    expect(await screen.findByDisplayValue('Znak')).toBeInTheDocument() // dictionary: label, not id
    expect(screen.getByLabelText('Liczba stron')).toHaveValue('420,5') // Polish decimal comma
    expect(screen.getByRole('radio', { name: '—' })).toBeChecked() // yes/no not set
    // Incomplete (Twarda oprawa missing): can't publish.
    expect(screen.getByText('Kompletność 2/3')).toBeInTheDocument()
    expect(screen.getByText('Brakuje: Twarda oprawa')).toBeInTheDocument()
    expect(screen.getByRole('radio', { name: 'Aktywny' })).toBeDisabled()
  })

  it('saves with If-Match and only the category attributes, then shows the new version', async () => {
    await openEditPage()

    fireEvent.click(screen.getByRole('radio', { name: 'Tak' }))
    fireEvent.click(screen.getByRole('radio', { name: 'Aktywny' }))
    fireEvent.click(screen.getByRole('button', { name: 'Zapisz' }))

    expect(await screen.findByText('Zapisano zmiany.')).toBeInTheDocument()
    const [put] = requestsTo(fetchMock, 'PUT', '/api/products/1')
    expect(put!.headers['If-Match']).toBe('"3"')
    expect(put!.body).toEqual({
      name: 'Lalka',
      ean: '5901234123457',
      categoryId: 7,
      status: 'ACTIVE',
      attributes: [
        { attributeId: 1, values: ['Bolesław Prus'] },
        { attributeId: 2, values: [55] },
        { attributeId: 3, values: [420.5] },
        { attributeId: 4, values: [true] },
      ],
    })
  })

  it('shows server validation errors next to the fields', async () => {
    vi.unstubAllGlobals()
    fetchMock = api(() =>
      json(422, { code: 'VALIDATION_FAILED', errors: [{ field: 'ean', code: 'EAN_TAKEN', message: 'taken' }] }),
    )
    await openEditPage()

    fireEvent.click(screen.getByRole('button', { name: 'Zapisz' }))

    expect(await screen.findByText('Inny produkt ma już ten EAN')).toBeInTheDocument()
    expect(screen.getByText('Popraw zaznaczone pola.')).toBeInTheDocument()
  })

  it('on a conflict shows the differences and can overwrite with the new version', async () => {
    const current = { ...lalka, name: 'Lalka (wyd. II)', version: 4 }
    let calls = 0
    vi.unstubAllGlobals()
    fetchMock = api((request) =>
      ++calls === 1
        ? json(409, { code: 'VERSION_CONFLICT', current })
        : { ...current, ...(request.body as object), version: 5 },
    )
    await openEditPage()

    fireEvent.click(screen.getByRole('button', { name: 'Zapisz' }))

    const dialog = within(await screen.findByRole('dialog'))
    expect(dialog.getByText('Produkt został zmieniony przez inną osobę')).toBeInTheDocument()
    const row = dialog.getByText('Nazwa').closest('tr')!
    expect(within(row).getByText('Lalka')).toBeInTheDocument()
    expect(within(row).getByText('Lalka (wyd. II)')).toBeInTheDocument()

    fireEvent.click(dialog.getByRole('button', { name: 'Nadpisz moimi zmianami' }))

    expect(await screen.findByText('Zapisano zmiany.')).toBeInTheDocument()
    const puts = requestsTo(fetchMock, 'PUT', '/api/products/1')
    expect(puts.map((p) => p.headers['If-Match'])).toEqual(['"3"', '"4"'])
    expect((puts[1]!.body as { name: string }).name).toBe('Lalka')
  })

  it('on a conflict can reload the current version instead', async () => {
    const current = { ...lalka, name: 'Lalka (wyd. II)', version: 4 }
    vi.unstubAllGlobals()
    fetchMock = api(() => json(409, { code: 'VERSION_CONFLICT', current }))
    await openEditPage()

    fireEvent.click(screen.getByRole('button', { name: 'Zapisz' }))
    fireEvent.click(await screen.findByRole('button', { name: /Wczytaj aktualną wersję/ }))

    await waitFor(() => expect(screen.getByLabelText(/Nazwa/)).toHaveValue('Lalka (wyd. II)'))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('warns which values a category change drops, then shows the new category fields', async () => {
    await openEditPage()

    fireEvent.click(screen.getByLabelText(/Kategoria/, { selector: 'input' }))
    fireEvent.click(await screen.findByRole('option', { name: 'Elektronika' }))

    const dialog = within(await screen.findByRole('dialog'))
    expect(dialog.getByText(/Nowa kategoria „Elektronika”/)).toBeInTheDocument()
    expect(dialog.getByText('Autor').parentElement).toHaveTextContent('Autor: Bolesław Prus')
    expect(dialog.getByText('Wydawnictwo').parentElement).toHaveTextContent('Wydawnictwo: Znak')
    expect(dialog.getByText('Liczba stron').parentElement).toHaveTextContent('Liczba stron: 420,5')

    fireEvent.click(dialog.getByRole('button', { name: 'Zmień kategorię' }))

    expect(await screen.findByLabelText('Moc')).toBeInTheDocument()
    expect(screen.queryByText('Bolesław Prus')).not.toBeInTheDocument()
  })

  it('creates a product and continues on its edit page', async () => {
    vi.unstubAllGlobals()
    fetchMock = api()
    const products = fetchMock.getMockImplementation()!
    fetchMock.mockImplementation(async (input, init) =>
      String(input) === '/api/products' && init?.method === 'POST'
        ? json(201, { ...lalka, ...JSON.parse(String(init.body)), version: 0 })
        : products(input, init),
    )
    const router = renderApp('/products/new')

    expect(await screen.findByText('Wybierz kategorię, aby zobaczyć jej atrybuty.')).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText(/Nazwa/), { target: { value: 'Lalka' } })
    fireEvent.change(screen.getByLabelText(/EAN/), { target: { value: '5901234123457' } })
    fireEvent.click(screen.getByLabelText(/Kategoria/, { selector: 'input' }))
    fireEvent.click(await screen.findByRole('option', { name: 'Książki > Literatura' }))
    fireEvent.change(await screen.findByLabelText('Liczba stron'), { target: { value: '12,5' } })
    fireEvent.click(screen.getByRole('button', { name: 'Utwórz produkt' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/products/1'))
    expect(await screen.findByText('Produkt został utworzony.')).toBeInTheDocument()
    expect(requestsTo(fetchMock, 'POST', '/api/products')[0]!.body).toEqual({
      name: 'Lalka',
      ean: '5901234123457',
      categoryId: 7,
      status: 'DRAFT',
      attributes: [{ attributeId: 3, values: [12.5] }],
    })
  })

  it('adds a missing dictionary value inline and selects it', async () => {
    await openEditPage()
    const publisher = screen.getByLabelText(/Wydawnictwo/, { selector: 'input' })

    // Mantine treats changes to an unfocused input as autofill, not typing.
    publisher.focus()
    fireEvent.change(publisher, { target: { value: 'Nowa Era' } })
    fireEvent.click(await screen.findByRole('option', { name: '+ Dodaj „Nowa Era”' }, { timeout: 2000 }))

    expect(await screen.findByText('Dodano „Nowa Era” do słownika.')).toBeInTheDocument()
    expect(requestsTo(fetchMock, 'POST', '/api/attributes/2/dictionary-entries')[0]!.body).toEqual({ value: 'Nowa Era' })
    await waitFor(() => expect(publisher).toHaveValue('Nowa Era'))
  })

  it('asks before leaving with unsaved changes, and not after saving', async () => {
    const router = renderApp('/products/1')
    await screen.findByText('Bolesław Prus')

    fireEvent.change(screen.getByLabelText(/Nazwa/), { target: { value: 'Lalka (zmieniona)' } })
    fireEvent.click(screen.getByRole('link', { name: /Wróć do listy/ }))

    const dialog = within(await screen.findByRole('dialog'))
    expect(dialog.getByText(/Masz niezapisane zmiany/)).toBeInTheDocument()
    fireEvent.click(dialog.getByRole('button', { name: 'Zostań' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(router.state.location.pathname).toBe('/products/1')
    expect(screen.getByLabelText(/Nazwa/)).toHaveValue('Lalka (zmieniona)')

    fireEvent.click(screen.getByRole('button', { name: 'Zapisz' }))
    await screen.findByText('Zapisano zmiany.')
    fireEvent.click(screen.getByRole('link', { name: /Wróć do listy/ }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/products'))
  })

  it('can leave without saving', async () => {
    const router = renderApp('/products/1')
    await screen.findByText('Bolesław Prus')

    fireEvent.click(screen.getByRole('radio', { name: 'Tak' }))
    fireEvent.click(screen.getByRole('link', { name: /Wróć do listy/ }))
    fireEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Opuść bez zapisywania' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/products'))
  })

  it('explains a lost connection when saving', async () => {
    vi.unstubAllGlobals()
    fetchMock = api(() => {
      throw new TypeError('Failed to fetch')
    })
    await openEditPage()

    fireEvent.click(screen.getByRole('button', { name: 'Zapisz' }))

    expect(await screen.findByText(/Brak połączenia z serwerem/)).toBeInTheDocument()
  })
})
