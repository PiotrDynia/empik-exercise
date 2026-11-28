import { Select } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import { useMemo, useState } from 'react'
import { useAttributes, useDictionaryEntry, useDictionarySearch } from '../../api/catalog'
import { pl } from '../../i18n/pl'

type Props = {
  attributeId: number | undefined
  entryId: number | undefined
  onChange: (attributeId: number | undefined, entryId: number | undefined) => void
}

/**
 * "All products of publisher X": pick a dictionary attribute, then one of its values. Values are
 * searched on the server (dictionaries can have 50k entries); the selected value's label is
 * fetched by id, so a filter restored from a link shows its name.
 */
export function DictionaryFilter({ attributeId, entryId, onChange }: Props) {
  const attributes = useAttributes('DICTIONARY')
  const selected = useDictionaryEntry(entryId)
  // A link may carry only the entry; its attribute is then known from the entry itself.
  const effectiveAttributeId = attributeId ?? selected.data?.attributeId

  const [searchText, setSearchText] = useState('')
  // Mantine puts the selected label into the search field; don't search for the label itself.
  const query = searchText === selected.data?.value ? '' : searchText
  const [debouncedQuery] = useDebouncedValue(query, 250)
  const results = useDictionarySearch(effectiveAttributeId, debouncedQuery)

  const attributeOptions = useMemo(
    () => (attributes.data ?? []).map((a) => ({ value: String(a.id), label: a.name })),
    [attributes.data],
  )

  const entryOptions = useMemo(() => {
    const items = results.data?.items ?? []
    const options = items.map((e) => ({ value: String(e.id), label: e.value }))
    // The selected value must be among the options for Select to display it.
    if (selected.data && !items.some((e) => e.id === selected.data.id)) {
      options.unshift({ value: String(selected.data.id), label: selected.data.value })
    }
    return options
  }, [results.data, selected.data])

  return (
    <>
      <Select
        label={pl.filters.attribute}
        placeholder={pl.filters.attributePlaceholder}
        data={attributeOptions}
        value={effectiveAttributeId !== undefined ? String(effectiveAttributeId) : null}
        onChange={(value) => {
          setSearchText('')
          onChange(value ? Number(value) : undefined, undefined)
        }}
        searchable
        clearable
        nothingFoundMessage={pl.filters.nothingFound}
        w={200}
      />
      <Select
        label={pl.filters.value}
        placeholder={effectiveAttributeId ? pl.filters.valuePlaceholder : pl.filters.valueNeedsAttribute}
        data={entryOptions}
        value={entryId !== undefined ? String(entryId) : null}
        onChange={(value) => onChange(effectiveAttributeId, value ? Number(value) : undefined)}
        searchable
        searchValue={searchText}
        onSearchChange={setSearchText}
        filter={({ options }) => options} // already filtered by the server
        clearable
        disabled={effectiveAttributeId === undefined}
        nothingFoundMessage={pl.filters.nothingFound}
        description={results.data?.hasMore && query ? pl.filters.moreResults : undefined}
        w={240}
      />
    </>
  )
}
