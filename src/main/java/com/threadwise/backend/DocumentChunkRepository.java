package com.threadwise.backend;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentChunkRepository
        extends JpaRepository<DocumentChunk, Long> {

    List<DocumentChunk>
    findByOwnerEmailIgnoreCaseAndDocument_IdOrderByPageNumberAscChunkIndexAsc(
            String ownerEmail,
            String documentId
    );

    void deleteByDocument_Id(String documentId);
}