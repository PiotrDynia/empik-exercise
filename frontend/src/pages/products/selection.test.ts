import { describe, expect, it } from 'vitest'
import { listSearchSchema } from './listSearch'
import { currentSelection, selectedCount, toBulkSelection, toggleIds, type Selection } from './selection'

const search = listSearchSchema.parse({ q: 'lampa', category: '12', page: '2' })

describe('selection', () => {
  it('ticks and unticks ids, keeping them across pages and sorting', () => {
    let selection = toggleIds(undefined, search, [1, 2, 3], true)
    selection = toggleIds(selection, { ...search, page: 3, sort: 'name,asc' }, [2], false)

    expect(selection.mode === 'IDS' && [...selection.ids]).toEqual([1, 3])
    expect(currentSelection(selection, { ...search, page: 5 })).toBe(selection)
  })

  it('no longer applies once the filters change', () => {
    const selection = toggleIds(undefined, search, [1], true)

    expect(currentSelection(selection, { ...search, status: 'DRAFT' })).toBeUndefined()
    expect(currentSelection(toggleIds(selection, search, [1], false), search)).toBeUndefined() // empty
  })

  it('turns into the request: ids, or the filters with the API names', () => {
    const ids = toggleIds(undefined, search, [7, 8], true)
    const all: Selection = { filterKey: ids.filterKey, mode: 'FILTER' }

    expect(toBulkSelection(ids, search)).toEqual({ type: 'IDS', ids: [7, 8] })
    expect(toBulkSelection(all, search)).toEqual({
      type: 'FILTER',
      filter: { q: 'lampa', categoryId: 12, status: undefined, entryId: undefined },
    })
    expect(selectedCount(ids, 48_213)).toBe(2)
    expect(selectedCount(all, 48_213)).toBe(48_213)
  })
})
