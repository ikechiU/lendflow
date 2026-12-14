import type { RouteObject } from 'react-router'
import { LandingPage } from '@/pages/LandingPage'
import { NotFoundPage } from '@/pages/NotFoundPage'
import { RouteError } from '@/pages/RouteError'

/**
 * The landing page is in the main bundle; sign-in, sign-up and the app load on demand, so forms,
 * validation and the app shell don't count against the landing page's JavaScript budget.
 */
export const routes: RouteObject[] = [
  {
    // Catches failed lazy loads (for example a page file renamed by a newer deploy) and render errors.
    errorElement: <RouteError />,
    children: [
  { path: '/', element: <LandingPage /> },
  { path: '/login', lazy: () => import('@/pages/LoginPage').then((m) => ({ Component: m.LoginPage })) },
  {
    path: '/confirm-email',
    lazy: () => import('@/pages/EmailLinkPage').then((m) => ({ Component: () => <m.EmailLinkPage mode="confirm" /> })),
  },
  {
    path: '/unsubscribe',
    lazy: () => import('@/pages/EmailLinkPage').then((m) => ({ Component: () => <m.EmailLinkPage mode="unsubscribe" /> })),
  },
  { path: '/register', lazy: () => import('@/pages/RegisterPage').then((m) => ({ Component: m.RegisterPage })) },
  {
    path: '/app',
    lazy: () => import('@/app/RequireAuth').then((m) => ({ Component: m.RequireAuth })),
    children: [
      { index: true, lazy: () => import('@/app/HomePage').then((m) => ({ Component: m.HomePage })) },
      { path: 'apply/:id?', lazy: () => import('@/app/applications/ApplyPage').then((m) => ({ Component: m.ApplyPage })) },
      {
        path: 'applications',
        lazy: () => import('@/app/applications/ApplicationsPage').then((m) => ({ Component: m.ApplicationsPage })),
      },
      {
        path: 'applications/:id',
        lazy: () => import('@/app/applications/ApplicationPage').then((m) => ({ Component: m.ApplicationPage })),
      },
      { path: 'loans', lazy: () => import('@/app/loans/LoansPage').then((m) => ({ Component: m.LoansPage })) },
      { path: 'loans/:id', lazy: () => import('@/app/loans/LoanPage').then((m) => ({ Component: m.LoanPage })) },
      { path: 'collections', lazy: () => import('@/app/collections/CollectionsPage').then((m) => ({ Component: m.CollectionsPage })) },
      { path: 'dashboard', lazy: () => import('@/app/dashboard/DashboardPage').then((m) => ({ Component: m.DashboardPage })) },
      { path: 'inbox', lazy: () => import('@/app/InboxPage').then((m) => ({ Component: m.InboxPage })) },
      { path: 'products', lazy: () => import('@/app/products/ProductsPage').then((m) => ({ Component: m.ProductsPage })) },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
    ],
  },
]
