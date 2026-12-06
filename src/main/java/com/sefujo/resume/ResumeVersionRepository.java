package com.sefujo.resume;

import com.sefujo.resume.entity.ResumeVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ResumeVersionRepository extends JpaRepository<ResumeVersion, Long> {
    Optional<ResumeVersion> findByResumeIdAndType(Long resumeId, ResumeVersionType type);
    Optional<ResumeVersion> findByResumeIdAndJobIdAndType(Long resumeId, Long jobId, ResumeVersionType type);
    Optional<ResumeVersion> findByIdAndResumeIdAndResumeUserId(Long versionId, Long resumeId, Long userId);

    // LEFT JOIN FETCH loads the job and company in the same query (a BASE version has no job),
    // so building the list doesn't run one extra query per version.
    @Query("""
           SELECT v FROM ResumeVersion v
           LEFT JOIN FETCH v.job j
           LEFT JOIN FETCH j.company
           WHERE v.resume.id = :resumeId AND v.type = :type
           ORDER BY v.createdAt DESC
           """)
    List<ResumeVersion> findAllWithJobByResumeIdAndType(@Param("resumeId") Long resumeId,
                                                        @Param("type") ResumeVersionType type);
}
