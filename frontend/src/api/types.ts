/** Shapes of the backend API (see the Spring controllers). */

export type ProductStatus = 'DRAFT' | 'ACTIVE'
export type AttributeType = 'TEXT' | 'NUMBER' | 'BOOLEAN' | 'DICTIONARY'

export type PageResponse<T> = {
  items: T[]
  page: number // 0-based
  size: number
  total: number
  totalPages: number
}

export type ProductListItem = {
  id: number
  name: string
  ean: string
  categoryId: number
  categoryPath: string
  status: ProductStatus
  requiredFilled: number
  requiredTotal: number
  updatedAt: string // ISO instant
}

export type CategoryNode = {
  id: number
  name: string
  children: CategoryNode[]
}

export type AttributeSummary = {
  id: number
  code: string
  name: string
  type: AttributeType
  multiValued: boolean
}

export type DictionaryEntry = {
  id: number
  attributeId: number
  value: string
}

export type DictionarySearchResponse = {
  items: DictionaryEntry[]
  hasMore: boolean
}

export type EffectiveAttribute = AttributeSummary & {
  required: boolean
  inherited: boolean
  definedInCategoryId: number
  definedInCategoryName: string
}

export type CategoryAttributes = {
  categoryId: number
  path: string
  requiredCount: number
  attributes: EffectiveAttribute[] // inherited first, then the category's own
}

/** One value as JSON: text, number, yes/no, or a dictionary entry id, depending on the attribute type. */
export type AttributeJsonValue = string | number | boolean

export type ProductDetails = {
  id: number
  ean: string
  name: string
  categoryId: number
  categoryPath: string
  status: ProductStatus
  requiredFilled: number
  requiredTotal: number
  version: number
  createdAt: string
  updatedAt: string
  attributes: { attributeId: number; values: AttributeJsonValue[] }[]
  dictionaryEntries: DictionaryEntry[]
}

/** POST/PUT body. PUT is a full replace: attributes left out lose their values. */
export type ProductRequest = {
  ean: string
  name: string
  categoryId: number | null
  status: ProductStatus
  attributes: { attributeId: number; values: AttributeJsonValue[] }[]
}

/** `field` is name | ean | categoryId | status | attributes.<id> */
export type FieldViolation = { field: string; code: string; message: string }

export type BulkOperation = 'SET' | 'CLEAR'
export type BulkJobStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED'
export type BulkItemStatus = 'PENDING' | 'UPDATED' | 'UNCHANGED' | 'SKIPPED' | 'FAILED'

/** The list's filter, with the API's parameter names. */
export type BulkFilter = { q?: string; categoryId?: number; status?: ProductStatus; entryId?: number }

export type BulkSelection = { type: 'IDS'; ids: number[] } | { type: 'FILTER'; filter: BulkFilter }

export type BulkJobRequest = {
  selection: BulkSelection
  attributeId: number
  operation: BulkOperation
  values: AttributeJsonValue[]
}

export type BulkJob = {
  id: number
  status: BulkJobStatus
  attributeId: number
  attributeName: string | null
  operation: BulkOperation
  values: AttributeJsonValue[]
  dictionaryEntries: { id: number; value: string }[]
  selection: { type: 'IDS'; count: number } | { type: 'FILTER'; filter: BulkFilter }
  total: number
  processed: number
  updated: number
  unchanged: number
  skipped: number
  failed: number
  /** Skipped and failed items by reason, e.g. { WOULD_BREAK_ACTIVE: 7 } */
  reasons: Record<string, number>
  error: string | null
  createdAt: string
  startedAt: string | null
  finishedAt: string | null
}

export type BulkJobItem = {
  productId: number
  name: string
  ean: string
  categoryPath: string
  status: BulkItemStatus
  reason: string | null
}
