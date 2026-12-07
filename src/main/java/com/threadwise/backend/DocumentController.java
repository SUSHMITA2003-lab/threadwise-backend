package com.threadwise.backend;

import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class DocumentController {

    private static final int CHUNK_SIZE = 2500;
    private static final int CHUNK_OVERLAP = 300;

    private final UploadedDocumentRepository documentRepository;
    private final DocumentPageRepository pageRepository;
    private final DocumentChunkRepository chunkRepository;
    private final EmbeddingModel embeddingModel;

    public DocumentController(
            UploadedDocumentRepository documentRepository,
            DocumentPageRepository pageRepository,
            DocumentChunkRepository chunkRepository,
            EmbeddingModel embeddingModel
    ) {
        this.documentRepository = documentRepository;
        this.pageRepository = pageRepository;
        this.chunkRepository = chunkRepository;
        this.embeddingModel = embeddingModel;
    }

    @PostMapping(
            value = "/api/documents/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @Transactional
    public UploadResponse uploadDocument(
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        validatePdf(file);

        PagePdfDocumentReader reader = new PagePdfDocumentReader(
                file.getResource(),
                PdfDocumentReaderConfig.builder()
                        .withPagesPerDocument(1)
                        .build()
        );

        List<Document> extractedPages = reader.read();

        int characterCount = extractedPages.stream()
                .map(Document::getText)
                .filter(Objects::nonNull)
                .mapToInt(String::length)
                .sum();

        String documentId = UUID.randomUUID().toString();
        String ownerEmail = authentication.getName();

        UploadedDocument uploadedDocument = documentRepository.save(
                new UploadedDocument(
                        documentId,
                        file.getOriginalFilename(),
                        extractedPages.size(),
                        characterCount,
                        ownerEmail
                )
        );

        List<DocumentPage> pagesToSave = new ArrayList<>();
        List<DocumentChunk> chunksToSave = new ArrayList<>();

        for (int pageIndex = 0; pageIndex < extractedPages.size(); pageIndex++) {
            String pageText = extractedPages.get(pageIndex).getText();
            String content = pageText == null ? "" : pageText;
            int pageNumber = pageIndex + 1;

            // Keep saving full pages for the existing chat flow.
            pagesToSave.add(
                    new DocumentPage(uploadedDocument, pageNumber, content)
            );

            // Split each page into smaller sections.
            List<String> pageChunks = splitIntoChunks(content);

            for (int chunkIndex = 0; chunkIndex < pageChunks.size(); chunkIndex++) {
                String chunkText = pageChunks.get(chunkIndex);

                DocumentChunk chunk = new DocumentChunk(
                        uploadedDocument,
                        ownerEmail,
                        pageNumber,
                        chunkIndex + 1,
                        chunkText
                );

                // Create and save this chunk's embedding.
                chunk.setEmbeddingJson(embeddingToJson(chunkText));
                chunksToSave.add(chunk);
            }
        }

        pageRepository.saveAll(pagesToSave);
        chunkRepository.saveAll(chunksToSave);

        return new UploadResponse(
                uploadedDocument.getId(),
                uploadedDocument.getFileName(),
                uploadedDocument.getPageCount(),
                uploadedDocument.getCharacterCount()
        );
    }

    @GetMapping("/api/documents")
    public List<DocumentSummary> getDocuments(
            Authentication authentication
    ) {
        return documentRepository
                .findAllByOwnerEmailIgnoreCaseOrderByUploadedAtDesc(
                        authentication.getName()
                )
                .stream()
                .map(document -> new DocumentSummary(
                        document.getId(),
                        document.getFileName(),
                        document.getPageCount(),
                        document.getCharacterCount()
                ))
                .toList();
    }

    private List<String> splitIntoChunks(String text) {
        List<String> chunks = new ArrayList<>();

        if (text == null || text.isBlank()) {
            return chunks;
        }

        int start = 0;

        while (start < text.length()) {
            int end = Math.min(start + CHUNK_SIZE, text.length());

            // Prefer ending at a space so a word is not split in half.
            if (end < text.length()) {
                int lastSpace = text.lastIndexOf(' ', end);

                if (lastSpace > start + CHUNK_SIZE / 2) {
                    end = lastSpace;
                }
            }

            String chunk = text.substring(start, end).trim();

            if (!chunk.isBlank()) {
                chunks.add(chunk);
            }

            if (end >= text.length()) {
                break;
            }

            // Overlap neighboring chunks so context is not lost at boundaries.
            start = Math.max(start + 1, end - CHUNK_OVERLAP);

            while (start < text.length()
                    && Character.isWhitespace(text.charAt(start))) {
                start++;
            }
        }

        return chunks;
    }

    private String embeddingToJson(String text) {
        return Arrays.toString(embeddingModel.embed(text));
    }

    private void validatePdf(MultipartFile file) {
        String fileName = file.getOriginalFilename();

        if (file.isEmpty()) {
            throw new IllegalArgumentException("Select a PDF file.");
        }

        if (fileName == null || !fileName.toLowerCase().endsWith(".pdf")) {
            throw new IllegalArgumentException("Only PDF files are supported.");
        }
    }

    public record UploadResponse(
            String id,
            String fileName,
            int pageCount,
            int characterCount
    ) {
    }

    public record DocumentSummary(
            String id,
            String fileName,
            int pageCount,
            int characterCount
    ) {
    }
}