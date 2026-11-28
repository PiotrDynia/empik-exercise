import { z } from 'zod'
import type { ProductListParams } from '../../api/products'

/**
 * The product list's state lives in the URL: filters, sorting and page survive a refresh, and the
 * address bar is a shareable link to the exact view. Every field falls back to a safe value via
 * `.catch()`, so a hand-edited or outdated link never breaks the page.
 */

export const SORTS = ['updatedAt,desc', 'updatedAt,asc', 'name,asc', 'name,desc'] as const
export type Sort = (typeof SORTS)[number]

export const PAGE_SIZES = [25, 50, 100] as const

/** Values left out of the URL when equal to these (clean links). */
export const LIST_SEARCH_DEFAULTS = { sort: 'updatedAt,desc', page: 1, size: 50 } as const

/** Name search needs 3+ characters (trigram index); 8-13 digits is an EAN (prefix). */
export const MIN_NAME_QUERY = 3

export function isSearchableQuery(query: string): boolean {
  const q = query.trim()
  return q.length >= MIN_NAME_QUERY || /^\d{8,13}$/.test(q)
}

const optionalId = z.coerce.number().int().positive().optional().catch(undefined)

export const listSearchSchema = z.object({
  q: z
    .string()
    .trim()
    .max(100)
    .optional()
    .transform((q) => (q && isSearchableQuery(q) ? q : undefined))
    .catch(undefined),
  category: optionalId,
  status: z.enum(['DRAFT', 'ACTIVE']).optional().catch(undefined),
  /** Selected dictionary attribute; UI-only (the API filters by entry alone). */
  attr: optionalId,
  entry: optionalId,
  sort: z.enum(SORTS).default(LIST_SEARCH_DEFAULTS.sort).catch(LIST_SEARCH_DEFAULTS.sort),
  /** 1-based in the URL (what users see); the API is 0-based. */
  page: z.coerce.number().int().min(1).default(LIST_SEARCH_DEFAULTS.page).catch(LIST_SEARCH_DEFAULTS.page),
  size: z.coerce
    .number()
    .pipe(z.union([z.literal(25), z.literal(50), z.literal(100)]))
    .default(LIST_SEARCH_DEFAULTS.size)
    .catch(LIST_SEARCH_DEFAULTS.size),
})

export type ListSearch = z.output<typeof listSearchSchema>

export function toApiParams(search: ListSearch): ProductListParams {
  return {
    q: search.q,
    categoryId: search.category,
    status: search.status,
    entryId: search.entry,
    sort: search.sort,
    page: search.page - 1,
    size: search.size,
  }
}

export type SortField = 'name' | 'updatedAt'

/** Clicking a column: same column flips direction; a new column starts with its natural direction. */
export function nextSort(current: Sort, field: SortField): Sort {
  const [currentField, currentDir] = current.split(',') as [SortField, 'asc' | 'desc']
  if (currentField === field) return `${field},${currentDir === 'asc' ? 'desc' : 'asc'}`
  return field === 'name' ? 'name,asc' : 'updatedAt,desc'
}
