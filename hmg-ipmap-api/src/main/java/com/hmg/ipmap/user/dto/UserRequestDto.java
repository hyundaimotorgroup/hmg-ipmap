package com.hmg.ipmap.user.dto;

import com.hmg.ipmap.user.UserResponseTemplateEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

public record UserRequestDto(
        @Schema(description = "The name of the new user", example = "John Doe")
                @NotBlank(message = "name is required")
                @Size(
                        min = 2,
                        max = 100,
                        message = "name length must be between {min} and {max} characters")
                String name,
        @Schema(
                        description = "The IP Location response template for this user. ",
                        example = "DEFAULT",
                        nullable = true)
                UserResponseTemplateEnum responseTemplate) {}
