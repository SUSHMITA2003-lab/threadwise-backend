package com.threadwise.backend;

import jakarta.persistence.*;

@Entity
@Table(name = "document_chunks")
public class DocumentChunk {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private UploadedDocument document;

    @Column(nullable = false)
    private String ownerEmail;

    @Column(nullable = false)
    private int pageNumber;

    @Column(nullable = false)
    private int chunkIndex;

    @Lob
    @Column(columnDefinition = "LONGTEXT", nullable = false)
    private String content;

    /*
     * We will save the embedding here in a later step.
     * For example: "[0.12, -0.04, 0.31]"
     */
    @Lob
    @Column(columnDefinition = "LONGTEXT")
    private String embeddingJson;

    protected DocumentChunk() {
    }

    public DocumentChunk(
            UploadedDocument document,
            String ownerEmail,
            int pageNumber,
            int chunkIndex,
            String content
    ) {
        this.document = document;
        this.ownerEmail = ownerEmail;
        this.pageNumber = pageNumber;
        this.chunkIndex = chunkIndex;
        this.content = content;
    }

    public Long getId() {
        return id;
    }

    public UploadedDocument getDocument() {
        return document;
    }

    public String getOwnerEmail() {
        return ownerEmail;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public int getChunkIndex() {
        return chunkIndex;
    }

    public String getContent() {
        return content;
    }

    public String getEmbeddingJson() {
        return embeddingJson;
    }

    public void setEmbeddingJson(String embeddingJson) {
        this.embeddingJson = embeddingJson;
    }
}