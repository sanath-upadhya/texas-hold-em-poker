import { Navigate, type RouteObject } from 'react-router';
import { LoginPage } from '../features/auth/LoginPage';
import { RegisterPage } from '../features/auth/RegisterPage';
import { VerifyEmailPage } from '../features/auth/VerifyEmailPage';
import { LobbyPage } from '../features/lobby/LobbyPage';
import { GuestOnly, RequireAuth } from './guards';

export const routes: RouteObject[] = [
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
    children: [{ path: '/lobby', element: <LobbyPage /> }],
  },
  { path: '*', element: <Navigate to="/lobby" replace /> },
];
