import type { RouteObject } from 'react-router'
import { LandingPage } from '@/pages/LandingPage'
import { NotFoundPage } from '@/pages/NotFoundPage'

/**
 * The landing page is in the main bundle; sign-in, sign-up and the app load on demand, so forms,
 * validation and the app shell don't count against the landing page's JavaScript budget.
 */
export const routes: RouteObject[] = [
  { path: '/', element: <LandingPage /> },
  { path: '/login', lazy: () => import('@/pages/LoginPage').then((m) => ({ Component: m.LoginPage })) },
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
      { path: 'products', lazy: () => import('@/app/products/ProductsPage').then((m) => ({ Component: m.ProductsPage })) },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
]
