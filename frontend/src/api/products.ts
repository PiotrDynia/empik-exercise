import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { apiGet, type QueryParams } from './client'
import type { PageResponse, ProductListItem } from './types'

export type ProductListParams = {
  q?: string
  categoryId?: number
  status?: string
  entryId?: number
  sort: string
  page: number // 0-based, as the API expects
  size: number
}

export function useProducts(params: ProductListParams) {
  return useQuery({
    queryKey: ['products', 'list', params],
    queryFn: ({ signal }) => apiGet<PageResponse<ProductListItem>>('/api/products', params as QueryParams, signal),
    // Keep showing the current page while the next one loads: no flicker when paging/filtering.
    placeholderData: keepPreviousData,
  })
}
