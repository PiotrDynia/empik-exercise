import { TextInput } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import { useEffect, useRef, useState } from 'react'
import { pl } from '../../i18n/pl'
import { isSearchableQuery } from './listSearch'

type Props = {
  /** Current query from the URL. */
  value: string | undefined
  onSearch: (query: string | undefined) => void
}

/**
 * Debounced name/EAN search. The text field is local state; only searchable queries (3+
 * characters, or an EAN) reach the URL. Changes coming from the URL (back button, "clear
 * filters") are reflected in the field, but not echoes of what we just pushed, so a URL update
 * landing mid-typing never overwrites what the user is typing.
 */
export function SearchBox({ value, onSearch }: Props) {
  const [text, setText] = useState(value ?? '')
  const [debounced] = useDebouncedValue(text, 300)
  const lastPushed = useRef(value)

  useEffect(() => {
    const query = isSearchableQuery(debounced) ? debounced.trim() : undefined
    if (query !== lastPushed.current) {
      lastPushed.current = query
      onSearch(query)
    }
  }, [debounced, onSearch])

  useEffect(() => {
    if (value !== lastPushed.current) {
      lastPushed.current = value
      setText(value ?? '')
    }
  }, [value])

  const tooShort = text.trim().length > 0 && !isSearchableQuery(text)

  return (
    <TextInput
      label={pl.filters.search}
      placeholder={pl.filters.searchPlaceholder}
      value={text}
      onChange={(e) => setText(e.currentTarget.value)}
      description={tooShort ? pl.filters.searchTooShort : undefined}
      w={240}
    />
  )
}
