import type { AuthApi } from '@sanath-upadhya/auth/core';
import type { Endpoints } from '../api/endpoints';
import type {
  PasswordResetResponse,
  PendingRegistrationResponse,
  RegisterRequest,
  UserResponse,
} from '../api/types';

const registration = (r: PendingRegistrationResponse) => ({ ...r, id: r.registrationId });
const reset = (r: PasswordResetResponse) => ({ ...r, id: r.resetId });

/**
 * The game's sign-in endpoints in the shape `@sanath-upadhya/auth` calls: the game answers with
 * its full user and names the ids `registrationId`/`resetId`.
 */
export function createGameAuthApi(api: Endpoints): AuthApi<UserResponse> {
  return {
    login: api.login,
    register: async (input) => registration(await api.register(input as RegisterRequest)),
    verifyRegistration: ({ id, code }) => api.verifyRegistration({ registrationId: id, code }),
    resendRegistrationCode: async (id) => registration(await api.resendCode(id)),
    forgotPassword: async (email) => reset(await api.forgotPassword(email)),
    resetPassword: ({ id, code, newPassword }) =>
      api.resetPassword({ resetId: id, code, newPassword }),
    resendResetCode: async (id) => reset(await api.resendResetCode(id)),
  };
}
