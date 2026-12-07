package com.threadwise.backend;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentPageRepository
        extends JpaRepository<DocumentPage, Long> {

    List<DocumentPage>
    findByDocument_IdOrderByPageNumberAsc(
            String documentId
    );

    void deleteByDocument_Id(String documentId);
}