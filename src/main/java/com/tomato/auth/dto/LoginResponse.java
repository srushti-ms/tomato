package com.tomato.auth.dto;

import com.tomato.user.dto.UserResponse;


import com.tomato.user.dto.*;
import com.tomato.auth.dto.*;
public record LoginResponse(String token, UserResponse user) {}
