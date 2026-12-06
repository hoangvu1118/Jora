package com.sefujo.resume.dto;

import com.sefujo.resume.content.ResumeContent;
import jakarta.validation.constraints.NotNull;

public record UpdateVersionContentRequest(
        @NotNull ResumeContent content
) {}
