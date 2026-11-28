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
