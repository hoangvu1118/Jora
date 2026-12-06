package com.sefujo.resume.dto;

import java.time.LocalDateTime;

// The user's newest active resume. baseVersion is null until the BASE version is made.
public record CurrentResumeResponse(
        Long id,
        String fileName,
        LocalDateTime createdAt,
        ResumeVersionBriefResponse baseVersion
) {}
