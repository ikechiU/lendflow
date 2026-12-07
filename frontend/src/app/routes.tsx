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
    children: [{ index: true, lazy: () => import('@/app/HomePage').then((m) => ({ Component: m.HomePage })) }],
  },
  { path: '*', element: <NotFoundPage /> },
]
