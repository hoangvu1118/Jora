package com.sefujo.resume.dto;

import com.sefujo.resume.ResumeVersionStatus;

import java.time.LocalDateTime;

// One row in a list of versions. No content, so the list stays small.
// jobId, jobTitle and companyName are null for a BASE version (it has no job).
public record VersionSummaryResponse(
        Long id,
        ResumeVersionStatus status,
        Long jobId,
        String jobTitle,
        String companyName,
        LocalDateTime createdAt
) {}
