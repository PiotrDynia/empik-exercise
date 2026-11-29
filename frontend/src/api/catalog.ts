import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useMemo } from 'react'
import { apiGet, apiSend } from './client'
import type {
  AttributeSummary,
  AttributeType,
  CategoryAttributes,
  CategoryNode,
  DictionaryEntry,
  DictionarySearchResponse,
} from './types'

/** Categories and attributes are read-only at runtime: fetch once per session. */
const STATIC = { staleTime: Infinity, gcTime: Infinity } as const

export function useCategoryTree() {
  return useQuery({
    queryKey: ['categories', 'tree'],
    queryFn: ({ signal }) => apiGet<CategoryNode[]>('/api/categories/tree', undefined, signal),
    ...STATIC,
  })
}

export type CategoryOption = { id: number; name: string; path: string; depth: number }

/** The tree flattened depth-first (parents before children), each with its full path. */
export function flattenCategories(nodes: CategoryNode[], parentPath = '', depth = 1): CategoryOption[] {
  return nodes.flatMap((node) => {
    const path = parentPath ? `${parentPath} > ${node.name}` : node.name
    return [{ id: node.id, name: node.name, path, depth }, ...flattenCategories(node.children, path, depth + 1)]
  })
}

export function useCategoryOptions() {
  const tree = useCategoryTree()
  const options = useMemo(() => (tree.data ? flattenCategories(tree.data) : []), [tree.data])
  return { ...tree, options }
}

export function useAttributes(type?: AttributeType) {
  return useQuery({
    queryKey: ['attributes', type ?? 'all'],
    queryFn: ({ signal }) => apiGet<AttributeSummary[]>('/api/attributes', { type }, signal),
    ...STATIC,
  })
}

/** Server-side autocomplete; dictionaries can have 50k entries, so they are never loaded whole. */
export function useDictionarySearch(attributeId: number | undefined, query: string) {
  return useQuery({
    queryKey: ['dictionary', attributeId, 'search', query],
    queryFn: ({ signal }) =>
      apiGet<DictionarySearchResponse>(`/api/attributes/${attributeId}/dictionary-entries`, { q: query, limit: 20 }, signal),
    enabled: attributeId !== undefined,
    placeholderData: keepPreviousData,
    staleTime: 60_000,
  })
}

/** Label of a single entry, e.g. for a dictionary filter restored from the URL. */
export function useDictionaryEntry(id: number | undefined) {
  return useQuery({
    queryKey: ['dictionary-entry', id],
    queryFn: ({ signal }) => apiGet<DictionaryEntry>(`/api/dictionary-entries/${id}`, undefined, signal),
    enabled: id !== undefined,
    staleTime: Infinity,
  })
}

export function categoryAttributesQuery(categoryId: number) {
  return {
    queryKey: ['categories', categoryId, 'attributes'],
    queryFn: ({ signal }: { signal: AbortSignal }) =>
      apiGet<CategoryAttributes>(`/api/categories/${categoryId}/attributes`, undefined, signal),
    ...STATIC,
  }
}

/** The attributes a product of the category has (own and inherited), for the dynamic form. */
export function useCategoryAttributes(categoryId: number | null) {
  return useQuery({ ...categoryAttributesQuery(categoryId ?? 0), enabled: categoryId !== null })
}

/** Adds a dictionary value; returns the existing entry when it differs only in case or spacing. */
export async function addDictionaryEntry(attributeId: number, value: string) {
  const { data, status } = await apiSend<DictionaryEntry>('POST', `/api/attributes/${attributeId}/dictionary-entries`, { value })
  return { entry: data, created: status === 201 }
}
