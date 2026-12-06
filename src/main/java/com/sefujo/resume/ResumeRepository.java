package com.sefujo.resume;

import com.sefujo.resume.entity.Resume;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ResumeRepository extends JpaRepository<Resume, Long> {
    Optional<Resume> findByIdAndUserId(Long resumeId, Long userId);

    // The newest resume that is not archived
    Optional<Resume> findFirstByUserIdAndArchivedAtIsNullOrderByCreatedAtDesc(Long userId);
}
