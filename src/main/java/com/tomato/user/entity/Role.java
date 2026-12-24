package com.tomato.user.entity;



import com.tomato.user.entity.*;
import com.tomato.user.dto.*;
import java.util.Arrays;

public enum Role {
    CUSTOMER(1), RESTAURANT(2), RIDER(3), ADMIN(4);

    private final int code;

    Role(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static Role fromCode(int code) {
        return Arrays.stream(values()).filter(role -> role.code == code).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid role code"));
    }
}
