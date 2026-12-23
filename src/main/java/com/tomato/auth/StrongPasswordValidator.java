package com.tomato.auth;
import jakarta.validation.*;
public class StrongPasswordValidator implements ConstraintValidator<StrongPassword, String> {
    public boolean isValid(String value, ConstraintValidatorContext context) { return PasswordPolicy.isStrong(value); }
}
