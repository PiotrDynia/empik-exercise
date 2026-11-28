import { describe, expect, it } from 'vitest'
import { isSearchableQuery, listSearchSchema, nextSort, toApiParams } from './listSearch'

describe('listSearchSchema', () => {
  it('fills defaults for an empty URL', () => {
    expect(listSearchSchema.parse({})).toEqual({ sort: 'updatedAt,desc', page: 1, size: 50 })
  })

  it('coerces URL strings into typed values', () => {
    expect(
      listSearchSchema.parse({ q: ' lampa ', category: '12', status: 'DRAFT', attr: '2', entry: '7', sort: 'name,asc', page: '3', size: '100' }),
    ).toEqual({ q: 'lampa', category: 12, status: 'DRAFT', attr: 2, entry: 7, sort: 'name,asc', page: 3, size: 100 })
  })

  it('falls back to safe values instead of failing on a broken link', () => {
    expect(
      listSearchSchema.parse({ category: 'abc', status: 'PUBLISHED', sort: 'price,asc', page: '-4', size: '13', entry: '0' }),
    ).toEqual({ sort: 'updatedAt,desc', page: 1, size: 50 })
  })

  it('keeps an EAN as a string (leading zeros) and drops too-short name queries', () => {
    expect(listSearchSchema.parse({ q: '0012345678905' }).q).toBe('0012345678905')
    expect(listSearchSchema.parse({ q: 'la' }).q).toBeUndefined()
  })
})

describe('isSearchableQuery', () => {
  it('needs 3+ characters for names, accepts 8-13 digits as an EAN', () => {
    expect(isSearchableQuery('la')).toBe(false)
    expect(isSearchableQuery('lam')).toBe(true)
    expect(isSearchableQuery('59012345')).toBe(true)
  })
})

describe('toApiParams', () => {
  it('maps URL names to API names and the 1-based page to 0-based', () => {
    const search = listSearchSchema.parse({ q: 'lampa', category: '12', attr: '2', entry: '7', page: '3' })

    expect(toApiParams(search)).toEqual({
      q: 'lampa',
      categoryId: 12,
      status: undefined,
      entryId: 7,
      sort: 'updatedAt,desc',
      page: 2,
      size: 50,
    })
  })
})

describe('nextSort', () => {
  it('flips direction on the same column and uses a natural direction for a new one', () => {
    expect(nextSort('name,asc', 'name')).toBe('name,desc')
    expect(nextSort('name,desc', 'name')).toBe('name,asc')
    expect(nextSort('updatedAt,desc', 'name')).toBe('name,asc')
    expect(nextSort('name,asc', 'updatedAt')).toBe('updatedAt,desc')
  })
})
