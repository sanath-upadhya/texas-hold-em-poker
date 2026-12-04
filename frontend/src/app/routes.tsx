import { Navigate, type RouteObject } from 'react-router';
import { LoginPage } from '../features/auth/LoginPage';
import { RegisterPage } from '../features/auth/RegisterPage';
import { VerifyEmailPage } from '../features/auth/VerifyEmailPage';
import { LobbyPage } from '../features/lobby/LobbyPage';
import { ProfilePage } from '../features/profile/ProfilePage';
import { TermsPage } from '../features/legal/TermsPage';
import { RulesPage } from '../features/rules/RulesPage';
import { TablePage } from '../features/table/TablePage';
import { AppLayout } from './AppLayout';
import { GuestOnly, RequireAuth } from './guards';
import { SiteLayout } from './SiteLayout';

export const routes: RouteObject[] = [
  {
    // Every page gets the site footer.
    element: <SiteLayout />,
    children: [
      {
        element: <GuestOnly />,
        children: [
          { path: '/login', element: <LoginPage /> },
          { path: '/register', element: <RegisterPage /> },
          { path: '/register/verify', element: <VerifyEmailPage /> },
        ],
      },
      {
        element: <RequireAuth />,
        children: [
          {
            element: <AppLayout />,
            children: [
              { path: '/lobby', element: <LobbyPage /> },
              { path: '/rules', element: <RulesPage /> },
              { path: '/profile', element: <ProfilePage /> },
            ],
          },
          // Its own compact header, to leave room for the table on phones.
          { path: '/tables/:tableId', element: <TablePage /> },
        ],
      },
      // Public: linked from the footer, readable signed in or out.
      { path: '/terms', element: <TermsPage /> },
      { path: '*', element: <Navigate to="/lobby" replace /> },
    ],
  },
];
