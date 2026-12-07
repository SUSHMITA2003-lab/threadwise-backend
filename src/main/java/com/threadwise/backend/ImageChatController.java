package com.threadwise.backend;

import java.util.Set;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ImageChatController {

    private static final long MAX_IMAGE_SIZE =
            15L * 1024L * 1024L;

    private static final Set<String> ALLOWED_IMAGE_TYPES =
            Set.of(
                    "image/jpeg",
                    "image/png",
                    "image/webp"
            );

    private final ChatClient chatClient;

    public ImageChatController(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @PostMapping(
            value = "/api/images/analyze",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ImageAnalysisResponse analyzeImage(
            @RequestPart("file") MultipartFile file,
            @RequestPart(
                    value = "message",
                    required = false
            ) String message
    ) {
        validateImage(file);

        final String prompt =
                message == null || message.isBlank()
                        ? "Describe this image clearly. "
                            + "Explain the important objects, text, "
                            + "people and details visible in the image. "
                            + "Give only the final answer."
                        : message.trim()
                            + "\nGive only the final answer.";

        MimeType mimeType = getMimeType(file);

        try {
            String reply = chatClient
                    .prompt()
                    .options(
                            OllamaChatOptions.builder()
                                    .model("qwen3-vl:4b")
                                    .temperature(0.3)
                                    .numPredict(1000)
                    )
                    .user(user -> user
                            .text(prompt)
                            .media(
                                    mimeType,
                                    file.getResource()
                            )
                    )
                    .call()
                    .content();

            if (reply == null || reply.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "The image model returned an empty response. "
                                + "Please try the request again."
                );
            }

            return new ImageAnalysisResponse(
                    file.getOriginalFilename(),
                    reply.trim()
            );

        } catch (ResponseStatusException exception) {
            throw exception;

        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not analyse the image. "
                            + "Check that Ollama is running and "
                            + "qwen3-vl:4b is installed.",
                    exception
            );
        }
    }

    private void validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please select an image."
            );
        }

        if (file.getSize() > MAX_IMAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "The image must be 15 MB or smaller."
            );
        }

        String contentType = file.getContentType();

        if (contentType == null
                || !ALLOWED_IMAGE_TYPES.contains(
                        contentType.toLowerCase()
                )) {
            throw new ResponseStatusException(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Only JPG, JPEG, PNG and WebP images "
                            + "are supported."
            );
        }
    }

    private MimeType getMimeType(MultipartFile file) {
        String contentType = file.getContentType();

        if (contentType == null || contentType.isBlank()) {
            return MimeTypeUtils.IMAGE_JPEG;
        }

        return MimeTypeUtils.parseMimeType(contentType);
    }

    public record ImageAnalysisResponse(
            String fileName,
            String reply
    ) {
    }
}