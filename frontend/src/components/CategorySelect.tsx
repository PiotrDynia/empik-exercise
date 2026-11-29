import { Select, Text, VisuallyHidden, type SelectProps } from '@mantine/core'
import { useMemo, useState } from 'react'
import type { CategoryOption } from '../api/catalog'

type Props = Omit<SelectProps, 'data' | 'renderOption' | 'searchable' | 'searchValue' | 'onSearchChange' | 'limit'> & {
  categories: CategoryOption[]
}

const INDENT_REM = 0.9

/**
 * Category picker that reads like the tree: options come in tree order (parent, then its children),
 * shown as the category's own name indented by depth. Typing still searches the full path
 * ("kryminał" finds it under any parent), and while searching each match shows its full path, since
 * results come from different branches.
 *
 * Not capped: all ~500 options render (Mantine has no virtualization, but 500 short rows open
 * instantly). An expandable tree-select would fit a 6-level tree better; see README "What's next".
 */
export function CategorySelect({ categories, value, ...props }: Props) {
  const [search, setSearch] = useState('')

  const data = useMemo(() => categories.map((c) => ({ value: String(c.id), label: c.path })), [categories])
  const byId = useMemo(() => new Map(categories.map((c) => [String(c.id), c])), [categories])

  // Mantine doesn't filter while the search text equals the selected label (it fills the input with it),
  // so that case is browsing too.
  const selectedPath = value ? byId.get(value)?.path : undefined
  const browsing = search.trim() === '' || search === selectedPath

  return (
    <Select
      {...props}
      value={value}
      data={data}
      searchable
      searchValue={search}
      onSearchChange={setSearch}
      maxDropdownHeight={360}
      renderOption={({ option }) => {
        const category = byId.get(option.value)
        if (!category || !browsing) return option.label
        return (
          <>
            {/* Screen readers (and tests) get the full path; the indentation is visual only. */}
            <VisuallyHidden>{category.path}</VisuallyHidden>
            <Text
              aria-hidden
              data-depth={category.depth}
              size="sm"
              fw={category.depth === 1 ? 600 : undefined}
              pl={`${(category.depth - 1) * INDENT_REM}rem`}
            >
              {category.name}
            </Text>
          </>
        )
      }}
    />
  )
}
