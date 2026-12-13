package br.com.davidlopes.servicedesk.identity;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegistrationRequest(
        @NotBlank @Size(min = 2, max = 80) @Pattern(regexp = "[^\\p{Cc}]+") String displayName,
        @NotBlank @Email @Size(max = 254) @Pattern(regexp = "[^\\p{Cc}]+") String email,
        @NotBlank @RegistrationRequest.ValidPassword String password) {

    public RegistrationRequest {
        displayName = displayName == null ? null : displayName.strip();
        email = normalizeEmail(email);
    }

    static String normalizeEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    @Documented
    @Constraint(validatedBy = PasswordValidator.class)
    @Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
    @Retention(RetentionPolicy.RUNTIME)
    public @interface ValidPassword {
        String message() default "Informe pelo menos 12 caracteres e no máximo 72 bytes UTF-8.";
        Class<?>[] groups() default {};
        Class<? extends Payload>[] payload() default {};
    }

    public static class PasswordValidator implements ConstraintValidator<ValidPassword, String> {
        @Override
        public boolean isValid(String password, ConstraintValidatorContext context) {
            return password == null || (password.codePointCount(0, password.length()) >= 12
                    && password.getBytes(StandardCharsets.UTF_8).length <= 72);
        }
    }

    @Override
    public String toString() {
        return "RegistrationRequest[redacted]";
    }
}
