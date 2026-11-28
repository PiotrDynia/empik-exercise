import { describe, expect, it } from 'vitest'
import { formatNumber, pluralize } from './format'

const forms = { one: 'produkt', few: 'produkty', many: 'produktów' }

describe('pluralize (Polish)', () => {
  it.each([
    [0, 'produktów'],
    [1, 'produkt'],
    [2, 'produkty'],
    [4, 'produkty'],
    [5, 'produktów'],
    [12, 'produktów'],
    [22, 'produkty'],
    [25, 'produktów'],
    [48213, 'produktów'],
    [48222, 'produkty'],
  ])('%i → %s', (count, expected) => {
    expect(pluralize(count, forms)).toBe(expected)
  })
})

describe('formatNumber', () => {
  it('groups like Polish typography: none for 4 digits, a (non-breaking) space from 5', () => {
    expect(formatNumber(5121)).toBe('5121')
    expect(formatNumber(48213).replace(/\s/g, ' ')).toBe('48 213')
  })
})
