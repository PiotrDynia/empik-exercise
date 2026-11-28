import {
  createRootRoute,
  createRoute,
  createRouter,
  redirect,
  type RouterHistory,
} from '@tanstack/react-router'
import { RootLayout } from './layout/RootLayout'
import { ProductListPage } from './pages/ProductListPage'
import { NotFoundPage } from './pages/NotFoundPage'

/*
 * Code-based route tree. With only a handful of routes, this avoids the file-based
 * router's codegen plugin and generated file, while keeping full type safety via `Register`.
 * Paths are English; all labels are Polish.
 */
const rootRoute = createRootRoute({
  component: RootLayout,
  notFoundComponent: NotFoundPage,
})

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
  component: ProductListPage,
})

const routeTree = rootRoute.addChildren([indexRoute, productsRoute])

export function createAppRouter(history?: RouterHistory) {
  return createRouter({ routeTree, history, defaultPreload: 'intent' })
}

declare module '@tanstack/react-router' {
  interface Register {
    router: ReturnType<typeof createAppRouter>
  }
}
