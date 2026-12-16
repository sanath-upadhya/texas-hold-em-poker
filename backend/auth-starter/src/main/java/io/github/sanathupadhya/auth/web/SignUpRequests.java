package io.github.sanathupadhya.auth.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** The request bodies of {@link SignUpController}. */
public final class SignUpRequests {

    private SignUpRequests() {
    }

    public record RegisterRequest(
            @NotBlank @Size(min = 3, max = 32)
            @Pattern(regexp = "^[A-Za-z0-9_]*$", message = "may only contain letters, digits and underscores")
            String username,
            @NotBlank @Email @Size(max = 255) String email,
            // BCrypt only uses the first 72 bytes; the service also checks the byte length.
            @NotBlank @Size(min = 8, max = 72) String password) {

        @Override
        public String toString() {
            return "RegisterRequest[username=" + username + ", email=" + email + ", password=***]";
        }
    }

    public record VerifyRequest(@NotNull UUID registrationId,
                                @NotNull @Pattern(regexp = "^\\d{6}$", message = "must be 6 digits") String code) {

        @Override
        public String toString() {
            return "VerifyRequest[registrationId=" + registrationId + ", code=***]";
        }
    }

    public record ResendRequest(@NotNull UUID registrationId) {
    }

    public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 255) String email) {

        @Override
        public String toString() {
            return "ForgotPasswordRequest[email=***]";
        }
    }

    public record ResetPasswordRequest(@NotNull UUID resetId,
                                       @NotNull @Pattern(regexp = "^\\d{6}$", message = "must be 6 digits") String code,
                                       @NotBlank @Size(min = 8, max = 72) String newPassword) {

        @Override
        public String toString() {
            return "ResetPasswordRequest[resetId=" + resetId + ", code=***, newPassword=***]";
        }
    }

    public record ResendResetRequest(@NotNull UUID resetId) {
    }
}
