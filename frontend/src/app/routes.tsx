import { Navigate, type RouteObject } from 'react-router';
import { ForgotPasswordPage } from '../features/auth/ForgotPasswordPage';
import { LoginPage } from '../features/auth/LoginPage';
import { RegisterPage } from '../features/auth/RegisterPage';
import { ResetPasswordPage } from '../features/auth/ResetPasswordPage';
import { VerifyEmailPage } from '../features/auth/VerifyEmailPage';
import { AdminPage } from '../features/admin/AdminPage';
import { AdminPlayerPage } from '../features/admin/AdminPlayerPage';
import { AnalyticsPage } from '../features/analytics/AnalyticsPage';
import { InvitePage } from '../features/invites/InvitePage';
import { HandPage } from '../features/history/HandPage';
import { HistoryPage } from '../features/history/HistoryPage';
import { CoachPage } from '../features/coach/CoachPage';
import { LeaderboardPage } from '../features/leaderboard/LeaderboardPage';
import { LobbyPage } from '../features/lobby/LobbyPage';
import { ProfilePage } from '../features/profile/ProfilePage';
import { PrivacyPage } from '../features/legal/PrivacyPage';
import { TermsPage } from '../features/legal/TermsPage';
import { PracticePage } from '../features/practice/PracticePage';
import { CreatePrivateTablePage } from '../features/private/CreatePrivateTablePage';
import { JoinPage } from '../features/private/JoinPage';
import { RulesPage } from '../features/rules/RulesPage';
import { TablePage } from '../features/table/TablePage';
import { AppLayout } from './AppLayout';
import { GuestOnly, RequireAdmin, RequireAuth, RequireStaff } from './guards';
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
          { path: '/forgot-password', element: <ForgotPasswordPage /> },
          { path: '/forgot-password/reset', element: <ResetPasswordPage /> },
        ],
      },
      {
        element: <RequireAuth />,
        children: [
          {
            element: <AppLayout />,
            children: [
              { path: '/lobby', element: <LobbyPage /> },
              { path: '/practice', element: <PracticePage /> },
              { path: '/private/new', element: <CreatePrivateTablePage /> },
              // Invite links; signed-out visitors come back here after signing in (RequireAuth).
              { path: '/join/:code', element: <JoinPage /> },
              { path: '/history', element: <HistoryPage /> },
              { path: '/history/latest', element: <HandPage /> },
              { path: '/history/hands/:handId', element: <HandPage /> },
              { path: '/coach', element: <CoachPage /> },
              { path: '/leaderboard', element: <LeaderboardPage /> },
              { path: '/rules', element: <RulesPage /> },
              { path: '/profile', element: <ProfilePage /> },
              {
                element: <RequireStaff />,
                children: [{ path: '/analytics', element: <AnalyticsPage /> }],
              },
              {
                element: <RequireAdmin />,
                children: [
                  { path: '/admin', element: <AdminPage /> },
                  { path: '/admin/users/:username', element: <AdminPlayerPage /> },
                ],
              },
            ],
          },
          // Its own compact header, to leave room for the table on phones.
          { path: '/tables/:tableId', element: <TablePage /> },
        ],
      },
      // A player's invite link: signed out it goes to sign-up, signed in it offers Add as a friend.
      { path: '/invite/:code', element: <InvitePage /> },
      // Public: linked from the footer, readable signed in or out.
      { path: '/terms', element: <TermsPage /> },
      { path: '/privacy', element: <PrivacyPage /> },
      { path: '*', element: <Navigate to="/lobby" replace /> },
    ],
  },
];
