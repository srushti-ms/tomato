package com.tomato.auth.security;




import com.tomato.auth.service.*;
import com.tomato.auth.security.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.controller.*;
import jakarta.validation.*;
public class StrongPasswordValidator implements ConstraintValidator<StrongPassword, String> {
    public boolean isValid(String value, ConstraintValidatorContext context) { return PasswordPolicy.isStrong(value); }
}
