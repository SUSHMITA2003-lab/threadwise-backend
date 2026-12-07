package com.threadwise.backend;

import jakarta.persistence.Entity;
import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "uploaded_documents")
public class UploadedDocument {

    @Id
    private String id;

    private String fileName;

    @Column(name = "owner_email", length = 320)
    private String ownerEmail;

    private int pageCount;

    private int characterCount;

    private LocalDateTime uploadedAt;

    protected UploadedDocument() {
    }

    public UploadedDocument(
            String id,
            String fileName,
            int pageCount,
            int characterCount
    ) {
        this(id, fileName, pageCount, characterCount, null);
    }

    public UploadedDocument(
            String id,
            String fileName,
            int pageCount,
            int characterCount,
            String ownerEmail
    ) {
        this.id = id;
        this.fileName = fileName;
        this.ownerEmail = ownerEmail;
        this.pageCount = pageCount;
        this.characterCount = characterCount;
        this.uploadedAt = LocalDateTime.now();
    }

    public String getId() {
        return id;
    }

    public String getFileName() {
        return fileName;
    }

    public String getOwnerEmail() {
        return ownerEmail;
    }

    public int getPageCount() {
        return pageCount;
    }

    public int getCharacterCount() {
        return characterCount;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }
}
