package com.sefujo.resume;

import com.sefujo.resume.dto.CurrentResumeResponse;
import com.sefujo.resume.dto.ResumeVersionBriefResponse;
import com.sefujo.resume.dto.TailoredResult;
import com.sefujo.resume.dto.UpdateVersionContentRequest;
import com.sefujo.resume.dto.UploadResumeResponse;
import com.sefujo.resume.dto.VersionSummaryResponse;
import com.sefujo.user.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/resume")
@RequiredArgsConstructor
public class ResumeController {
    private final ResumeService resumeService;
    private final ResumeVersionService resumeVersionService;
    private final UserService userService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadResumeResponse> resume(
            @RequestParam("file")MultipartFile file
            ) {
        long userId = userService.getCurrentUserId();
        UploadResumeResponse response = resumeService.uploadResume(userId, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // The app calls this on start, to find the user's CV after a page reload. 404 = no active resume.
    @GetMapping("/current")
    public ResponseEntity<CurrentResumeResponse> getCurrentResume() {
        long userId = userService.getCurrentUserId();
        CurrentResumeResponse response = resumeVersionService.getCurrentResume(userId);
        return ResponseEntity.ok(response);
    }

    // Example: GET /api/v1/resume/versions?type=TAILORED
    // Versions from ALL the user's resumes, archived ones too (resumeArchived = true), newest first.
    @GetMapping("/versions")
    public ResponseEntity<List<VersionSummaryResponse>> listAllVersions(@RequestParam ResumeVersionType type) {
        long userId = userService.getCurrentUserId();
        List<VersionSummaryResponse> response = resumeVersionService.listAllVersions(userId, type);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{resumeId}/extract")
    public ResponseEntity<String> extractResume(@PathVariable long resumeId) {
        long userId = userService.getCurrentUserId();
        String rawText = resumeService.extractResume(userId, resumeId);
        return ResponseEntity.status(HttpStatus.OK).body(rawText);
    }

    /*
    Create a base version for a resume
    */
    @PostMapping("/{resumeId}/versions")
    public ResponseEntity<ResumeVersionBriefResponse> structureVersion(@PathVariable long resumeId) {
        long userId = userService.getCurrentUserId();


        Optional<ResumeVersionBriefResponse> existing = resumeVersionService.findBaseResume(userId, resumeId);
        if(existing.isPresent()) { // Fail if Option.empty()
            return  ResponseEntity.status(HttpStatus.OK).body(existing.get());
        }

        // Call LLM to create a BASE version out of rawText
        ResumeVersionBriefResponse response = resumeVersionService.createResumeVersion(userId, resumeId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{resumeId}/versions/{versionId}")
    public ResponseEntity<ResumeVersionBriefResponse> getVersion(@PathVariable long resumeId, @PathVariable long versionId) {
        long userId = userService.getCurrentUserId();
        ResumeVersionBriefResponse response = resumeVersionService.getResumeVersion(userId, resumeId, versionId);
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    // Example: GET /api/v1/resume/5/versions?type=TAILORED  (newest first)
    @GetMapping("/{resumeId}/versions")
    public ResponseEntity<List<VersionSummaryResponse>> listVersions(
            @PathVariable long resumeId, @RequestParam ResumeVersionType type) {
        long userId = userService.getCurrentUserId();
        List<VersionSummaryResponse> response = resumeVersionService.listVersions(userId, resumeId, type);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{resumeId}/versions/{versionId}")
    public ResponseEntity<ResumeVersionBriefResponse> updateVersionContent(
            @PathVariable long resumeId, @PathVariable long versionId,
            @Valid @RequestBody UpdateVersionContentRequest request) {
        long userId = userService.getCurrentUserId();
        ResumeVersionBriefResponse response = resumeVersionService.updateVersionContent(userId, resumeId, versionId, request.content());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{resumeId}/versions/{versionId}/final")
    public ResponseEntity<ResumeVersionBriefResponse> markVersionFinal(
            @PathVariable long resumeId, @PathVariable long versionId) {
        long userId = userService.getCurrentUserId();
        ResumeVersionBriefResponse response = resumeVersionService.markVersionFinal(userId, resumeId, versionId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{resumeId}/archive")
    public ResponseEntity<Void> archiveResume(@PathVariable long resumeId) {
        long userId = userService.getCurrentUserId();
        resumeService.archiveResume(userId, resumeId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{resumeId}/tailor/{jobId}")
    public ResponseEntity<ResumeVersionBriefResponse> tailorResume(
            @PathVariable long resumeId, @PathVariable long jobId) {

        long userId = userService.getCurrentUserId();
        TailoredResult response = resumeVersionService.tailorResume(userId, resumeId, jobId);
        if(response.created()){
            return ResponseEntity.status(HttpStatus.CREATED).body(response.version());
        }
        return ResponseEntity.status(HttpStatus.OK).body(response.version());
    }

}
