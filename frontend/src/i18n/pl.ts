/**
 * All user-facing strings, in Polish. A plain typed object instead of an i18n library:
 * the UI has exactly one language, and this keeps lookups type-checked with zero runtime cost.
 * If a second language is needed, this shape maps 1:1 onto react-i18next resources.
 */
export const pl = {
  app: {
    title: 'Katalog produktów',
  },
  nav: {
    products: 'Produkty',
  },
  health: {
    checking: 'Sprawdzanie API…',
    up: 'API działa',
    down: 'API niedostępne',
  },
  status: {
    DRAFT: 'Draft',
    ACTIVE: 'Aktywny',
  },
  products: {
    title: 'Produkty',
    found: { one: 'produkt', few: 'produkty', many: 'produktów' },
    foundPrefix: 'Znaleziono',
    loadError: 'Nie udało się pobrać listy produktów.',
    retry: 'Spróbuj ponownie',
    empty: 'Brak produktów spełniających kryteria.',
    pageOutOfRange: 'Ta strona nie istnieje dla wybranych filtrów.',
    goToFirstPage: 'Przejdź do pierwszej strony',
    pageSize: 'Na stronie',
    columns: {
      name: 'Nazwa',
      ean: 'EAN',
      category: 'Kategoria',
      status: 'Status',
      completeness: 'Kompletność',
      updatedAt: 'Zmodyfikowano',
    },
    completenessHint: 'Uzupełnione wymagane atrybuty',
    sortAsc: 'rosnąco',
    sortDesc: 'malejąco',
  },
  filters: {
    search: 'Szukaj',
    searchPlaceholder: 'Nazwa lub EAN',
    searchTooShort: 'Wpisz co najmniej 3 znaki',
    category: 'Kategoria',
    categoryPlaceholder: 'Wszystkie kategorie',
    status: 'Status',
    statusAll: 'Wszystkie',
    attribute: 'Atrybut słownikowy',
    attributePlaceholder: 'Wybierz atrybut',
    value: 'Wartość',
    valuePlaceholder: 'Szukaj wartości',
    valueNeedsAttribute: 'Najpierw wybierz atrybut',
    nothingFound: 'Brak wyników',
    moreResults: 'Wpisz więcej znaków, aby zawęzić wyniki',
    clear: 'Wyczyść filtry',
  },
  notFound: {
    title: 'Nie znaleziono strony',
    backToList: 'Wróć do listy produktów',
  },
} as const
