import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { apiGet, apiSend, type QueryParams } from './client'
import type { PageResponse, ProductDetails, ProductListItem, ProductRequest } from './types'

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

export function useProduct(id: number) {
  return useQuery({
    queryKey: ['products', 'detail', id],
    queryFn: ({ signal }) => apiGet<ProductDetails>(`/api/products/${id}`, undefined, signal),
    staleTime: 0,
  })
}

export async function createProduct(request: ProductRequest): Promise<ProductDetails> {
  return (await apiSend<ProductDetails>('POST', '/api/products', request)).data
}

/** `version` is the one the user edited; the server answers 409 if someone saved in the meantime. */
export async function updateProduct(id: number, version: number, request: ProductRequest): Promise<ProductDetails> {
  return (await apiSend<ProductDetails>('PUT', `/api/products/${id}`, request, { 'If-Match': `"${version}"` })).data
}
