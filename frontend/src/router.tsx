import {
  createRootRoute,
  createRoute,
  createRouter,
  lazyRouteComponent,
  notFound,
  redirect,
  stripSearchParams,
  type RouterHistory,
} from '@tanstack/react-router'
import { RootLayout } from './layout/RootLayout'
import { CrashPage } from './pages/CrashPage'
import { NotFoundPage } from './pages/NotFoundPage'
import { LIST_SEARCH_DEFAULTS, listSearchSchema } from './pages/products/listSearch'
import { ProductListPage } from './pages/products/ProductListPage'

/*
 * Code-based route tree. With only a handful of routes, this avoids the file-based
 * router's codegen plugin and generated file, while keeping full type safety via `Register`.
 * Paths are English; all labels are Polish.
 */
const rootRoute = createRootRoute({
  component: RootLayout,
  notFoundComponent: NotFoundPage,
  errorComponent: CrashPage,
})

/*
 * The list is the landing page and loads with the app; the form and the bulk-job pages are separate
 * chunks fetched on first visit (or on hover, via defaultPreload: 'intent').
 */
const productPages = () => import('./pages/product/ProductPages')

const indexRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/',
  beforeLoad: () => {
    throw redirect({ to: '/products' })
  },
})

const productsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/products',
  validateSearch: listSearchSchema,
  // Defaults (first page, default sort/size) are left out of the URL: shorter, cleaner links.
  search: { middlewares: [stripSearchParams(LIST_SEARCH_DEFAULTS)] },
  component: ProductListPage,
})

const productCreateRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/products/new', // a static segment wins over $productId
  component: lazyRouteComponent(productPages, 'ProductCreatePage'),
})

const productEditRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/products/$productId',
  params: {
    parse: ({ productId }) => ({ productId: parseId(productId) }),
    stringify: ({ productId }) => ({ productId: String(productId) }),
  },
  component: lazyRouteComponent(productPages, 'ProductEditPage'),
})

const jobsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/jobs',
  component: lazyRouteComponent(() => import('./pages/jobs/BulkJobsPage'), 'BulkJobsPage'),
})

const jobRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/jobs/$jobId',
  params: {
    parse: ({ jobId }) => ({ jobId: parseId(jobId) }),
    stringify: ({ jobId }) => ({ jobId: String(jobId) }),
  },
  component: lazyRouteComponent(() => import('./pages/jobs/BulkJobPage'), 'BulkJobPage'),
})

const routeTree = rootRoute.addChildren([
  indexRoute,
  productsRoute,
  productCreateRoute,
  productEditRoute,
  jobsRoute,
  jobRoute,
])

/** A positive integer id from the path, or the not-found page. */
function parseId(raw: string): number {
  const id = Number(raw)
  if (!Number.isSafeInteger(id) || id <= 0) throw notFound()
  return id
}

/**
 * Flat query strings (`?q=lampa&category=12&page=2`) instead of the router's default JSON-encoded
 * values: readable, shareable links, and an EAN like 0012345678905 stays a string (no number
 * parsing). Types are restored by each route's zod schema.
 */
function parseSearch(searchStr: string): Record<string, string> {
  return Object.fromEntries(new URLSearchParams(searchStr))
}

function stringifySearch(search: Record<string, unknown>): string {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(search)) {
    if (value !== undefined && value !== null && value !== '') params.set(key, String(value))
  }
  const query = params.toString()
  return query ? `?${query}` : ''
}

export function createAppRouter(history?: RouterHistory) {
  return createRouter({
    routeTree,
    history,
    defaultPreload: 'intent',
    defaultErrorComponent: CrashPage,
    parseSearch,
    stringifySearch,
  })
}

declare module '@tanstack/react-router' {
  interface Register {
    router: ReturnType<typeof createAppRouter>
  }
  interface HistoryState {
    /** One-off message for the next page, e.g. "created" after the redirect to the edit page. */
    flash?: string
  }
}
