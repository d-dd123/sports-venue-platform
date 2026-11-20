package com.sportsvenue.user.registration.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;

public class Utf8ByteLengthValidator
        implements ConstraintValidator<Utf8ByteLength, String> {

    private int max;

    @Override
    public void initialize(Utf8ByteLength annotation) {
        this.max = annotation.max();
    }

    @Override
    public boolean isValid(
            String value, ConstraintValidatorContext context) {
        // 缺失值由 @NotNull 负责；这里只检查非空字符串的字节数。
        return value == null
                || value.getBytes(StandardCharsets.UTF_8).length <= max;
    }
}