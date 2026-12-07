package com.threadwise.backend;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UploadedDocumentRepository
        extends JpaRepository<UploadedDocument, String> {

    List<UploadedDocument> findAllByOrderByUploadedAtDesc();
    List<UploadedDocument> findAllByOwnerEmailIgnoreCaseOrderByUploadedAtDesc(String ownerEmail);
    Optional<UploadedDocument> findByIdAndOwnerEmailIgnoreCase(String id, String ownerEmail);
}
