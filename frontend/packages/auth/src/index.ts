export * from './core/index.ts';
export { AuthProvider } from './AuthProvider.tsx';
export { useSession } from './useSession.ts';
export {
  DEFAULT_PATHS,
  useAuthConfig,
  type AuthConfig,
  type AuthPaths,
  type AuthWords,
} from './config.ts';
export { GuestOnly, RequireAuth } from './guards.tsx';
export { LoginPage } from './LoginPage.tsx';
export { RegisterPage, type ExtraFieldsContext, type RegisterPageProps } from './RegisterPage.tsx';
export { VerifyEmailPage } from './VerifyEmailPage.tsx';
export { ForgotPasswordPage } from './ForgotPasswordPage.tsx';
export { ResetPasswordPage } from './ResetPasswordPage.tsx';
