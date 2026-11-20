package com.sportsvenue.user.registration.controller;

import com.sportsvenue.user.common.response.ApiResult;
import com.sportsvenue.user.registration.service.RegistrationService;
import com.sportsvenue.user.registration.dto.RegistrationAuthResult;
import com.sportsvenue.user.registration.dto.RegisterRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserRegistrationController {

    private final RegistrationService registrationService;

    public UserRegistrationController(RegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @PostMapping
    public ResponseEntity<ApiResult<RegistrationAuthResult>> register(
            @Valid @RequestBody RegisterRequest request
    ) {
        RegistrationAuthResult result = registrationService.register(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResult.success(result));
    }
}
