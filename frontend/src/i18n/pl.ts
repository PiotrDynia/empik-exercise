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
  products: {
    title: 'Produkty',
    placeholder: 'Lista produktów pojawi się tutaj.',
  },
  notFound: {
    title: 'Nie znaleziono strony',
    backToList: 'Wróć do listy produktów',
  },
} as const
