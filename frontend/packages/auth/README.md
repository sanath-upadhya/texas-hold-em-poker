# @sanath-upadhya/auth

Sign-in screens for React apps on Tailwind 4, TanStack Query, React Router and Zustand, talking to
the `auth-starter` Spring Boot module (`/api/auth`): sign in by username or email, two-step sign-up
with an emailed 6-digit code (auto-submit, resend countdown, expiry), forgot password, the
`RequireAuth` and `GuestOnly` route guards, and a session store that restores a saved session
and signs out when the token expires. Your layout, words and extra sign-up fields come in through
`AuthProvider`. It uses the design tokens and form controls of `@sanath-upadhya/ui`.

```bash
npm install @sanath-upadhya/auth @sanath-upadhya/ui
```

```css
/* src/index.css, after Tailwind */
@import '@sanath-upadhya/ui/theme.css';
@import '@sanath-upadhya/auth/theme.css';
```

```tsx
import {
  AuthProvider,
  GuestOnly,
  RequireAuth,
  LoginPage,
  RegisterPage,
  VerifyEmailPage,
  ForgotPasswordPage,
  ResetPasswordPage,
  createAuthApi,
  createAuthStore,
  browserTokenStorage,
} from '@sanath-upadhya/auth';

const store = createAuthStore<MyUser>(browserTokenStorage('myapp.session'));
// Your JSON request function: adds `Bearer ${store.getState().token}`, throws on an error status
// with `status` and the problem detail as `body`, signs out on a 401.
const authApi = createAuthApi<MyUser>(myApiClient);

<QueryClientProvider client={queryClient}>
  <AuthProvider
    config={{
      api: authApi,
      store,
      Layout: MyAuthLayout, // optional: wraps every screen (logo, art)
      paths: { home: '/dashboard' }, // optional: also login, register, verify, forgotPassword, resetPassword
      words: { registerIntro: "We'll email you a code. Welcome aboard!" }, // optional
      storagePrefix: 'myapp', // sessionStorage keys of a pending sign-up or reset
    }}
  >
    <Routes>
      <Route element={<GuestOnly />}>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/register/verify" element={<VerifyEmailPage />} />
        <Route path="/forgot-password" element={<ForgotPasswordPage />} />
        <Route path="/forgot-password/reset" element={<ResetPasswordPage />} />
      </Route>
      <Route element={<RequireAuth />}>
        <Route path="/dashboard" element={<Dashboard />} />
      </Route>
    </Routes>
  </AuthProvider>
</QueryClientProvider>;
```

Signing in always lands on `paths.home` (after sign-up with `{ welcome: true }` as navigation
state). `useSession((s) => s.token)` reads the session in your components;
`store.getState().signOut()` signs out.

Extra sign-up fields (an invite code, a Terms checkbox) go in through `RegisterPage`'s props:
`extraFields` renders them after the password (with the errors on them, yours or the server's),
`extraValues` adds their values to the request, `validateExtra` checks them first, `top` shows
something above the form and `onRegistered` runs once the code is sent. `LoginPage` takes
`notices` for messages above the form, and `RequireAuth` takes `onRedirect` (the path a signed-out
visitor asked for) and `children` (shown beside every signed-in page).

If your API isn't auth-starter's own, implement `AuthApi` over it. `/core` has the API client, the
session store, token storage (`browserTokenStorage`, `memoryTokenStorage`), the pending-code
storage, `readProblem` and the form checks, without React.
