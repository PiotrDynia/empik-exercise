import { describe, expect, it } from 'vitest'
import type { AttributeSummary, EffectiveAttribute, ProductDetails } from '../../api/types'
import {
  completeness,
  diff,
  droppedOnCategoryChange,
  emptyForm,
  formSnapshot,
  fromDetails,
  parseNumberInput,
  retainValues,
  serverErrors,
  toRequest,
  validate,
  type FormState,
} from './formModel'

function attr(id: number, type: EffectiveAttribute['type'], extra: Partial<EffectiveAttribute> = {}): EffectiveAttribute {
  return {
    id,
    code: `a${id}`,
    name: `Atrybut ${id}`,
    type,
    multiValued: false,
    required: false,
    inherited: false,
    definedInCategoryId: 1,
    definedInCategoryName: 'Książki',
    ...extra,
  }
}

const AUTHOR = attr(1, 'TEXT', { name: 'Autor', required: true, multiValued: true })
const PUBLISHER = attr(2, 'DICTIONARY', { name: 'Wydawnictwo', required: true })
const PAGES = attr(3, 'NUMBER', { name: 'Liczba stron' })
const HARDCOVER = attr(4, 'BOOLEAN', { name: 'Twarda oprawa', required: true })
const BOOK_ATTRIBUTES = [AUTHOR, PUBLISHER, PAGES, HARDCOVER]

function form(values: FormState['values'], patch: Partial<FormState> = {}): FormState {
  return { ...emptyForm(), name: 'Lalka', ean: '5901234123457', categoryId: 7, values, ...patch }
}

describe('parseNumberInput', () => {
  it('accepts a Polish decimal comma and spaces as thousands separators', () => {
    expect(parseNumberInput('12,5')).toBe(12.5)
    expect(parseNumberInput('12.5')).toBe(12.5)
    expect(parseNumberInput('1 000')).toBe(1000)
    expect(parseNumberInput('-3')).toBe(-3)
    expect(parseNumberInput('12,5,1')).toBeNull()
    expect(parseNumberInput('abc')).toBeNull()
  })
})

describe('completeness', () => {
  it('counts required attributes with a value; "Nie" counts, blank text does not', () => {
    const result = completeness(BOOK_ATTRIBUTES, { 1: ['  '], 4: [false] })

    expect(result.total).toBe(3)
    expect(result.filled).toBe(1)
    expect(result.missing.map((a) => a.name)).toEqual(['Autor', 'Wydawnictwo'])
  })
})

describe('validate', () => {
  it('checks basic fields', () => {
    expect(validate(form({}, { name: ' ', ean: '5901234123458', categoryId: null }), [])).toEqual({
      name: 'To pole jest wymagane',
      ean: 'Nieprawidłowy EAN-13 (13 cyfr z poprawną cyfrą kontrolną)',
      categoryId: 'To pole jest wymagane',
    })
  })

  it('marks missing required attributes only when publishing', () => {
    const values = { 1: ['Prus'] }
    expect(validate(form(values), BOOK_ATTRIBUTES)).toEqual({})
    expect(validate(form(values, { status: 'ACTIVE' }), BOOK_ATTRIBUTES)).toEqual({
      status: 'Aby opublikować, uzupełnij wymagane atrybuty',
      'attributes.2': 'Wymagane do publikacji',
      'attributes.4': 'Wymagane do publikacji',
    })
  })

  it('rejects numbers it cannot parse', () => {
    expect(validate(form({ 3: ['12,x'] }), BOOK_ATTRIBUTES)).toEqual({ 'attributes.3': 'Nieprawidłowa liczba' })
  })
})

describe('toRequest', () => {
  it('sends typed, trimmed values of the current category only', () => {
    const request = toRequest(
      form({ 1: [' Prus ', ''], 2: [55], 3: ['420,5'], 4: [false], 99: ['z innej kategorii'] }, { name: ' Lalka ' }),
      BOOK_ATTRIBUTES,
    )

    expect(request).toEqual({
      name: 'Lalka',
      ean: '5901234123457',
      categoryId: 7,
      status: 'DRAFT',
      attributes: [
        { attributeId: 1, values: ['Prus'] },
        { attributeId: 2, values: [55] },
        { attributeId: 3, values: [420.5] },
        { attributeId: 4, values: [false] },
      ],
    })
  })
})

describe('formSnapshot', () => {
  it('ignores emptied fields and surrounding spaces, but not real changes', () => {
    const base = form({ 1: ['Prus'] })

    expect(formSnapshot(form({ 1: [' Prus '], 3: [], 4: [] }))).toBe(formSnapshot(base))
    expect(formSnapshot(form({ 1: ['Prus'], 4: [false] }))).not.toBe(formSnapshot(base)) // "Nie" is a value
    expect(formSnapshot(form({ 1: ['Prus'] }, { name: 'Lalka 2' }))).not.toBe(formSnapshot(base))
  })
})

describe('fromDetails', () => {
  it('turns numbers into editable strings and keeps dictionary ids as ids', () => {
    const product = details({
      attributes: [
        { attributeId: 2, values: [55] },
        { attributeId: 3, values: [420.5] },
      ],
      dictionaryEntries: [{ id: 55, attributeId: 2, value: 'Znak' }],
    })

    const { form: state, labels } = fromDetails(product, BOOK_ATTRIBUTES)

    expect(state.values).toEqual({ 2: [55], 3: ['420,5'] })
    expect(labels).toEqual({ 55: 'Znak' })
  })
})

describe('serverErrors', () => {
  it('translates codes and keeps the first error per field', () => {
    expect(
      serverErrors([
        { field: 'ean', code: 'EAN_TAKEN', message: 'taken' },
        { field: 'ean', code: 'INVALID_EAN', message: 'invalid' },
        { field: 'attributes.2', code: 'SOMETHING_NEW', message: 'Server says no' },
      ]),
    ).toEqual({ ean: 'Inny produkt ma już ten EAN', 'attributes.2': 'Server says no' })
  })
})

describe('category change', () => {
  const ELECTRONICS = [attr(2, 'DICTIONARY'), attr(10, 'NUMBER')] // shares attribute 2

  it('lists attributes with values that the new category lacks, and keeps shared ones', () => {
    const values = { 1: ['Prus'], 2: [55], 3: [] }

    expect(droppedOnCategoryChange(values, BOOK_ATTRIBUTES, ELECTRONICS).map((a) => a.id)).toEqual([1])
    expect(retainValues(values, ELECTRONICS)).toEqual({ 2: [55] })
  })
})

describe('diff', () => {
  it('lists only fields that differ, with readable values', () => {
    const all: AttributeSummary[] = BOOK_ATTRIBUTES
    const mine = toRequest(form({ 1: ['Prus'], 2: [55], 4: [true] }), BOOK_ATTRIBUTES)
    const current = details({
      name: 'Lalka (wyd. II)',
      attributes: [
        { attributeId: 1, values: ['Prus'] },
        { attributeId: 2, values: [56] },
      ],
      dictionaryEntries: [{ id: 56, attributeId: 2, value: 'PIW' }],
    })

    expect(diff(mine, { 55: 'Znak' }, current, all, () => 'Książki')).toEqual([
      { field: 'name', label: 'Nazwa', mine: 'Lalka', theirs: 'Lalka (wyd. II)' },
      { field: 'attributes.2', label: 'Wydawnictwo', mine: 'Znak', theirs: 'PIW' },
      { field: 'attributes.4', label: 'Twarda oprawa', mine: 'Tak', theirs: '—' },
    ])
  })
})

function details(patch: Partial<ProductDetails>): ProductDetails {
  return {
    id: 1,
    ean: '5901234123457',
    name: 'Lalka',
    categoryId: 7,
    categoryPath: 'Książki',
    status: 'DRAFT',
    requiredFilled: 0,
    requiredTotal: 3,
    version: 3,
    createdAt: '2026-11-01T10:00:00Z',
    updatedAt: '2026-11-02T10:00:00Z',
    attributes: [],
    dictionaryEntries: [],
    ...patch,
  }
}
