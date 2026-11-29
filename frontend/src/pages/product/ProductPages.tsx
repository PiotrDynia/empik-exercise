import { Alert, Anchor, Center, Group, Loader, Stack, Text, Title } from '@mantine/core'
import { getRouteApi, useCanGoBack, useLocation, useRouter } from '@tanstack/react-router'
import { AnchorLink } from '../../components/links'
import { useAttributes } from '../../api/catalog'
import { ApiError } from '../../api/client'
import { useProduct } from '../../api/products'
import { pl } from '../../i18n/pl'
import { formatDateTime } from '../../lib/format'
import { emptyForm, fromDetails } from './formModel'
import { ProductForm } from './ProductForm'
import { errorMessage } from '../../lib/errors'

/** Back to the list; with history, a real "back" keeps the list's filters and page. */
function BackLink() {
  const router = useRouter()
  const canGoBack = useCanGoBack()
  return canGoBack ? (
    <Anchor component="button" type="button" size="sm" onClick={() => router.history.back()}>
      ← {pl.product.backToList}
    </Anchor>
  ) : (
    <AnchorLink to="/products" size="sm">
      ← {pl.product.backToList}
    </AnchorLink>
  )
}

export function ProductCreatePage() {
  const navigate = getRouteApi('/products/new').useNavigate()
  return (
    <Stack>
      <BackLink />
      <Title order={2}>{pl.product.newTitle}</Title>
      <ProductForm
        initial={{ form: emptyForm(), labels: {} }}
        onSaved={(product) =>
          navigate({
            to: '/products/$productId',
            params: { productId: product.id },
            replace: true,
            state: { flash: pl.product.created },
          })
        }
      />
    </Stack>
  )
}

const editRoute = getRouteApi('/products/$productId')

export function ProductEditPage() {
  const { productId } = editRoute.useParams()
  const flash = useLocation({ select: (l) => l.state.flash })
  const product = useProduct(productId)
  // Attribute types are needed to turn stored values into form inputs.
  const attributes = useAttributes()

  if (product.isPending || attributes.isPending) {
    return (
      <Center py="xl">
        <Loader />
      </Center>
    )
  }
  if (product.isError || attributes.isError) {
    const notFound = product.error instanceof ApiError && product.error.status === 404
    return (
      <Stack>
        <BackLink />
        <Alert color="red">
          {notFound ? pl.product.notFound : errorMessage(product.error ?? attributes.error, pl.product.loadError)}
        </Alert>
      </Stack>
    )
  }

  const data = product.data
  return (
    <Stack>
      <BackLink />
      <Group justify="space-between" align="baseline">
        <Title order={2}>{data.name}</Title>
        <Text size="sm" c="dimmed">
          {pl.product.createdAt} {formatDateTime(data.createdAt)} · {pl.product.updatedAt}{' '}
          {formatDateTime(data.updatedAt)} · {pl.product.version} {data.version}
        </Text>
      </Group>
      {/* Keyed by id: the form takes its initial state once; later refetches don't overwrite edits. */}
      <ProductForm
        key={data.id}
        initial={fromDetails(data, attributes.data)}
        product={data}
        initialNotice={flash}
        onSaved={() => {}}
      />
    </Stack>
  )
}
