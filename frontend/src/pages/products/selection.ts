import type { BulkFilter, BulkSelection } from '../../api/types'
import type { ListSearch } from './listSearch'

/** The backend's limit for ticked rows; larger sets go through "all matching the filters". */
export const MAX_SELECTED_IDS = 10_000

/**
 * Rows selected on the list: either ticked ids (across pages), or "all products matching the
 * filters" (tens of thousands, never loaded). A selection belongs to the filters it was made with:
 * when they change, it no longer applies (paging and sorting keep it).
 */
export type Selection =
  | { filterKey: string; mode: 'IDS'; ids: ReadonlySet<number> }
  | { filterKey: string; mode: 'FILTER' }

export function filterKey(search: ListSearch): string {
  return JSON.stringify([search.q ?? null, search.category ?? null, search.status ?? null, search.entry ?? null])
}

/** The list's filters with the API's names (same as the list query uses). */
export function toBulkFilter(search: ListSearch): BulkFilter {
  return { q: search.q, categoryId: search.category, status: search.status, entryId: search.entry }
}

export function toBulkSelection(selection: Selection, search: ListSearch): BulkSelection {
  return selection.mode === 'FILTER'
    ? { type: 'FILTER', filter: toBulkFilter(search) }
    : { type: 'IDS', ids: [...selection.ids] }
}

/** The selection if it was made with the current filters, otherwise none. */
export function currentSelection(selection: Selection | undefined, search: ListSearch): Selection | undefined {
  if (!selection || selection.filterKey !== filterKey(search)) return undefined
  if (selection.mode === 'IDS' && selection.ids.size === 0) return undefined
  return selection
}

export function toggleIds(
  selection: Selection | undefined,
  search: ListSearch,
  ids: number[],
  checked: boolean,
): Selection {
  const base = currentSelection(selection, search)
  const next = new Set(base?.mode === 'IDS' ? base.ids : [])
  for (const id of ids) {
    if (checked) next.add(id)
    else next.delete(id)
  }
  return { filterKey: filterKey(search), mode: 'IDS', ids: next }
}

/** How many products the selection covers; for FILTER that is the list's total. */
export function selectedCount(selection: Selection, total: number): number {
  return selection.mode === 'FILTER' ? total : selection.ids.size
}
