package com.sefujo.resume;

import com.sefujo.common.exception.ConflictException;
import com.sefujo.common.exception.RateLimitException;
import com.sefujo.common.exception.ResourceNotFound;
import com.sefujo.job.entity.Job;
import com.sefujo.job.repository.JobRepository;
import com.sefujo.resume.content.ResumeContent;
import com.sefujo.resume.content.TailorSection;
import com.sefujo.resume.dto.CurrentResumeResponse;
import com.sefujo.resume.dto.ResumeVersionBriefResponse;
import com.sefujo.resume.dto.TailoredResult;
import com.sefujo.resume.dto.VersionSummaryResponse;
import com.sefujo.resume.entity.Resume;
import com.sefujo.resume.entity.ResumeVersion;
import com.sefujo.resume.extractor.LLMLock;
import com.sefujo.resume.extractor.ResumeContentParser;
import com.sefujo.resume.extractor.ResumeTailor;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class ResumeVersionService {
    private final ResumeService resumeService;
    private final ResumeVersionRepository resumeVersionRepository;
    private final JobRepository jobRepository;
    private final ResumeContentParser resumeContentParser;
    private final ResumeTailor resumeTailor;
    private final LLMLock llmlock;

    private ResumeVersionBriefResponse toResumeVersionBriefResponse(ResumeVersion version) {
        return new ResumeVersionBriefResponse(
                version.getId(),
                version.getType(),
                version.getEditStatus(),
                version.getContent()
        );
    }

    public ResumeVersionBriefResponse createResumeVersion(Long userId, Long resumeId) {

        Resume resume = resumeService.getActiveResume(userId, resumeId);

        String rawText = resumeService.retrieveRawResume(resume);
        // Call Gemini for the reformat resume
        if(!llmlock.allowLLMRequest(userId)) {
            throw new RateLimitException("Too many Requests");
        }

        ResumeContent resumeContent = resumeContentParser.parse(rawText);

        ResumeVersion newVersion;
        try{
            newVersion = resumeVersionRepository.saveAndFlush(
                    new ResumeVersion(resume, resumeContent)
            );
        } catch (DataIntegrityViolationException e){
            // another request created the BASE first: return that one
            newVersion = resumeVersionRepository
                    .findByResumeIdAndType(resumeId, ResumeVersionType.BASE)
                    .orElseThrow(() -> e);   // shouldn't happen; if it does, it's a real error
        }
        return toResumeVersionBriefResponse(newVersion);
    }

    public Optional<ResumeVersionBriefResponse> findBaseResume(Long userId, Long resumeId) {
        resumeService.getOwnedResume(userId, resumeId);

        Optional<ResumeVersion> version = resumeVersionRepository.findByResumeIdAndType(resumeId, ResumeVersionType.BASE);
        if(version.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(toResumeVersionBriefResponse(version.get()));
    }

    private ResumeVersion getOwnedVersion(Long userId, Long resumeId, Long versionId) {
        return resumeVersionRepository.findByIdAndResumeIdAndResumeUserId(versionId, resumeId, userId)
                .orElseThrow(() -> new ResourceNotFound("Cannot found resume version for this Ids"));
    }

    public ResumeVersionBriefResponse getResumeVersion(Long userId, Long resumeId, Long versionId) {
        ResumeVersion version = getOwnedVersion(userId, resumeId, versionId);
        return toResumeVersionBriefResponse(version);
    }

    // Lives here (not in ResumeService) because it needs the BASE version too,
    // and ResumeService must not depend on this class.
    public CurrentResumeResponse getCurrentResume(Long userId) {
        Resume resume = resumeService.getCurrentResume(userId);

        ResumeVersionBriefResponse baseVersion = null;
        Optional<ResumeVersion> base = resumeVersionRepository.findByResumeIdAndType(resume.getId(), ResumeVersionType.BASE);
        if (base.isPresent()) {
            baseVersion = toResumeVersionBriefResponse(base.get());
        }

        return new CurrentResumeResponse(
                resume.getId(),
                resume.getFileName(),
                resume.getCreatedAt(),
                baseVersion
        );
    }

    // Reading is allowed on an archived resume, so this uses getOwnedResume (not getActiveResume)
    public List<VersionSummaryResponse> listVersions(Long userId, Long resumeId, ResumeVersionType type) {
        resumeService.getOwnedResume(userId, resumeId);

        List<ResumeVersion> versions = resumeVersionRepository.findAllWithJobByResumeIdAndType(resumeId, type);
        return toVersionSummaryResponses(versions);
    }

    // The Tailored CVs page lists copies from every resume, so they stay visible after a resume is archived.
    public List<VersionSummaryResponse> listAllVersions(Long userId, ResumeVersionType type) {
        List<ResumeVersion> versions = resumeVersionRepository.findAllWithJobByUserIdAndType(userId, type);
        return toVersionSummaryResponses(versions);
    }

    private List<VersionSummaryResponse> toVersionSummaryResponses(List<ResumeVersion> versions) {
        List<VersionSummaryResponse> result = new ArrayList<>();
        for (ResumeVersion version : versions) {
            result.add(toVersionSummaryResponse(version));
        }
        return result;
    }

    private VersionSummaryResponse toVersionSummaryResponse(ResumeVersion version) {
        Long jobId = null;
        String jobTitle = null;
        String companyName = null;

        Job job = version.getJob();
        if (job != null) {
            jobId = job.getId();
            jobTitle = job.getTitle();
            companyName = job.getCompany().getName();
        }

        Resume resume = version.getResume();
        return new VersionSummaryResponse(
                version.getId(),
                resume.getId(),
                resume.isArchived(),
                version.getEditStatus(),
                jobId,
                jobTitle,
                companyName,
                version.getCreatedAt()
        );
    }

    // DRAFT -> FINAL. Marking a FINAL version again changes nothing, so it just returns it.
    public ResumeVersionBriefResponse markVersionFinal(Long userId, Long resumeId, Long versionId) {
        resumeService.getActiveResume(userId, resumeId);
        ResumeVersion version = getOwnedVersion(userId, resumeId, versionId);

        version.submit();
        ResumeVersion saved = resumeVersionRepository.saveAndFlush(version);
        return toResumeVersionBriefResponse(saved);
    }

    // A DRAFT edit overwrites the same row. A FINAL version is locked, so the edit gets 409.
    public ResumeVersionBriefResponse updateVersionContent(Long userId, Long resumeId, Long versionId, ResumeContent content) {
        resumeService.getActiveResume(userId, resumeId);
        ResumeVersion version = getOwnedVersion(userId, resumeId, versionId);

        if (version.getEditStatus() == ResumeVersionStatus.FINAL) {
            throw new ConflictException("This CV is final, so it can't be edited");
        }

        version.updateContent(content);
        ResumeVersion saved = resumeVersionRepository.saveAndFlush(version);
        return toResumeVersionBriefResponse(saved);
    }

    private ResumeContent toResumeContent(ResumeContent resumeContent, TailorSection tailorSection) {
        return new ResumeContent(
                resumeContent.header(),
                resumeContent.education(),
                tailorSection.experiences(),
                tailorSection.projects(),
                tailorSection.skillGroups(),
                resumeContent.extraSections()
        );
    }

    public TailoredResult tailorResume(Long userId, Long resumeId, Long jobId) {
        Resume resume = resumeService.getActiveResume(userId, resumeId);

        ResumeVersion parentVersion = resumeVersionRepository.findByResumeIdAndType(resumeId, ResumeVersionType.BASE)
                .orElseThrow(() -> new ConflictException("Please create BASE Resume for this Id first"));

        ResumeVersion existingTailoredVersion = resumeVersionRepository.findByResumeIdAndJobIdAndType(resumeId, jobId, ResumeVersionType.TAILORED)
                .orElse(null);
        if(existingTailoredVersion != null) {
            return new TailoredResult(
                    toResumeVersionBriefResponse(existingTailoredVersion),
                    false
            );
        }

        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFound("Cannot found job for this Id"));

        ResumeContent content = parentVersion.getContent();
        TailorSection tailorSection = new TailorSection(
                content.experiences(),
                content.projects(),
                content.skillGroups()
        );
        String description = job.getDescription();

        if(!llmlock.allowLLMRequest(userId)) {
            throw new RateLimitException("Too many Requests");
        }

        TailorSection processedSection = resumeTailor.tailorSections(description, tailorSection);
        ResumeContent processedContent = toResumeContent(content, processedSection);

        ResumeVersion tailoredVersion = createTailorVersion(parentVersion, resume, processedContent, job);
        return new TailoredResult(
                toResumeVersionBriefResponse(tailoredVersion),
                true
        );
    }

    private ResumeVersion createTailorVersion(ResumeVersion version, Resume resume, ResumeContent content, Job job) {
        try{
            ResumeVersion newResumeVersion = new ResumeVersion();
            newResumeVersion.setResume(resume);
            newResumeVersion.setParentVersion(version);
            newResumeVersion.setJob(job);
            newResumeVersion.setType(ResumeVersionType.TAILORED);
            newResumeVersion.updateContent(content);
            return resumeVersionRepository.saveAndFlush(newResumeVersion);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("Can't save resume version, check if it has existed before");
        }
    }

}
