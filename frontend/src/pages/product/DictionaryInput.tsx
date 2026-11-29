import { Loader, MultiSelect, type OptionsFilter, Select } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import { useQueryClient } from '@tanstack/react-query'
import { type ReactNode, useMemo, useState } from 'react'
import { addDictionaryEntry, useDictionarySearch } from '../../api/catalog'
import type { EffectiveAttribute } from '../../api/types'
import { pl } from '../../i18n/pl'
import type { Labels } from './formModel'
import { errorMessage } from '../../lib/errors'

type Props = {
  attribute: EffectiveAttribute
  value: number[]
  labels: Labels
  onChange: (ids: number[], newLabels: Labels) => void
  label: ReactNode
  error?: string
}

const ADD = 'add:'

/** Options are already filtered by the server. */
const passThrough: OptionsFilter = ({ options }) => options

/** Same rule as the server's normalized_value: case and repeated/surrounding whitespace don't count. */
const normalize = (s: string) => s.trim().replace(/\s+/g, ' ').toLocaleLowerCase('pl')

/**
 * A dictionary value picker with server-side search (dictionaries can have 50k entries). When no
 * entry matches the typed text exactly, it offers "+ Dodaj „…”": the value is added to the
 * dictionary and selected. If it already existed (different case or spacing, or someone added it a
 * moment ago), the server returns the existing entry and that one is selected instead: no duplicates.
 */
export function DictionaryInput({ attribute, value, labels, onChange, label, error }: Props) {
  const queryClient = useQueryClient()
  const [searchText, setSearchText] = useState('')
  const [adding, setAdding] = useState(false)
  const [notice, setNotice] = useState<string>()
  const [addError, setAddError] = useState<string>()

  const first = value[0]
  const singleLabel = !attribute.multiValued && first !== undefined ? labels[first] : undefined
  // Mantine shows the selected label in the search field of a single Select; don't search for it.
  const query = searchText === singleLabel ? '' : searchText
  const [debouncedQuery] = useDebouncedValue(query, 250)
  const results = useDictionarySearch(attribute.id, debouncedQuery)

  const options = useMemo(() => {
    const items = results.data?.items ?? []
    const list = items.map((e) => ({ value: String(e.id), label: e.value }))
    // Selected values must be among the options for Mantine to display them.
    for (const id of value) {
      if (!items.some((e) => e.id === id)) list.unshift({ value: String(id), label: labels[id] ?? `#${id}` })
    }
    const typed = query.trim()
    const exact = items.some((e) => normalize(e.value) === normalize(typed))
    if (typed && !exact && debouncedQuery === query && !results.isFetching) {
      list.push({ value: ADD + typed, label: pl.product.dictionary.add(typed) })
    }
    return list
  }, [results.data, results.isFetching, value, labels, query, debouncedQuery])

  async function add(text: string) {
    setAdding(true)
    setAddError(undefined)
    try {
      const { entry, created } = await addDictionaryEntry(attribute.id, text)
      setNotice(created ? pl.product.dictionary.added(entry.value) : pl.product.dictionary.existed(entry.value))
      setSearchText(attribute.multiValued ? '' : entry.value)
      const ids = attribute.multiValued ? [...value.filter((id) => id !== entry.id), entry.id] : [entry.id]
      onChange(ids, { [entry.id]: entry.value })
      // The new value must show up in later searches of this dictionary.
      await queryClient.invalidateQueries({ queryKey: ['dictionary', attribute.id] })
    } catch (e) {
      setAddError(errorMessage(e, pl.product.dictionary.addError))
    } finally {
      setAdding(false)
    }
  }

  const common = {
    label,
    data: options,
    searchable: true,
    searchValue: searchText,
    onSearchChange: setSearchText,
    filter: passThrough,
    placeholder: pl.product.dictionary.search,
    nothingFoundMessage: pl.filters.nothingFound,
    withAsterisk: attribute.required,
    error: error ?? addError,
    description: notice ?? (results.data?.hasMore && query ? pl.filters.moreResults : undefined),
    disabled: adding,
    // Server search in progress (or the value being added): a spinner instead of the chevron.
    rightSection: results.isFetching || adding ? <Loader size="xs" aria-label={pl.product.dictionary.search} /> : undefined,
  } as const

  if (attribute.multiValued) {
    return (
      <MultiSelect
        {...common}
        value={value.map(String)}
        onChange={(selected) => {
          const toAdd = selected.find((v) => v.startsWith(ADD))
          if (toAdd) return void add(toAdd.slice(ADD.length))
          setNotice(undefined)
          onChange(selected.map(Number), labelsOf(selected, options))
        }}
      />
    )
  }
  return (
    <Select
      {...common}
      value={value.length > 0 ? String(value[0]) : null}
      clearable
      onChange={(selected) => {
        if (selected?.startsWith(ADD)) return void add(selected.slice(ADD.length))
        setNotice(undefined)
        onChange(selected ? [Number(selected)] : [], labelsOf(selected ? [selected] : [], options))
      }}
    />
  )
}

function labelsOf(ids: string[], options: { value: string; label: string }[]): Labels {
  return Object.fromEntries(
    options.filter((o) => ids.includes(o.value)).map((o) => [Number(o.value), o.label]),
  )
}
