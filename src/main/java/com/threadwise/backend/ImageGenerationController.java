package com.threadwise.backend;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/images")
public class ImageGenerationController {

    private static final String COMFY_URL = "http://127.0.0.1:8188";
    private static final String DEFAULT_NEGATIVE_PROMPT =
            "blurry, low quality, distorted, text, watermark";
    private static final String EDIT_NEGATIVE_PROMPT =
            "blurry, low quality, distorted face, malformed hands, extra fingers, text, watermark";

    private final RestClient comfyClient;
    private final ObjectMapper objectMapper;

    public ImageGenerationController(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper
    ) {
        this.comfyClient = restClientBuilder.baseUrl(COMFY_URL).build();
        this.objectMapper = objectMapper;
    }

    @PostMapping(
            value = "/generate",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.IMAGE_PNG_VALUE
    )
    public ResponseEntity<byte[]> generateImage(
            @org.springframework.web.bind.annotation.RequestBody ImageGenerationRequest request
    ) {
        if (request == null || request.prompt() == null || request.prompt().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Please enter a description for the image.");
        }

        try {
            ObjectNode workflow = loadWorkflow();
            setPrompt(workflow, "5", request.prompt().trim());
            String negativePrompt = request.negativePrompt();
            setPrompt(workflow, "6", negativePrompt == null || negativePrompt.isBlank()
                    ? DEFAULT_NEGATIVE_PROMPT : negativePrompt.trim());

            byte[] image = runWorkflow(workflow);
            return pngResponse(image, "threadwise-generated.png");
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Image generation was interrupted.", exception);
        } catch (IOException | RestClientException exception) {
            throw comfyError(exception);
        }
    }

    /** Uploads a reference photo to ComfyUI, runs an image-to-image workflow, and returns the edited PNG. */
    @PostMapping(
            value = "/edit",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.IMAGE_PNG_VALUE
    )
    public ResponseEntity<byte[]> editImage(
            @RequestParam("image") MultipartFile image,
            @RequestParam("prompt") String prompt,
            @RequestParam(value = "negativePrompt", required = false) String negativePrompt
    ) {
        if (image == null || image.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Attach a photo to edit.");
        }
        if (image.getSize() > 15L * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Please upload an image smaller than 15 MB.");
        }
        if (prompt == null || prompt.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Describe how you want to change the photo.");
        }
        String contentType = image.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Please upload a PNG, JPG, or WebP image.");
        }

        try {
            String uploadedImage = uploadToComfy(image);
            ObjectNode workflow = loadWorkflow();
            setPrompt(workflow, "5", prompt.trim());
            setPrompt(workflow, "6", negativePrompt == null || negativePrompt.isBlank()
                    ? EDIT_NEGATIVE_PROMPT : negativePrompt.trim());
            addImageToImageNodes(workflow, uploadedImage);

            byte[] result = runWorkflow(workflow);
            return pngResponse(result, "threadwise-edited.png");
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Image generation was interrupted.", exception);
        } catch (IOException | RestClientException exception) {
            throw comfyError(exception);
        }
    }

    private String uploadToComfy(MultipartFile file) throws IOException {
        String originalName = file.getOriginalFilename();
        String safeName = originalName == null || originalName.isBlank()
                ? "threadwise-upload.png"
                : originalName.replaceAll("[^a-zA-Z0-9._-]", "_");

        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        partHeaders.setContentDispositionFormData("image", safeName);

        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("image", new HttpEntity<>(new ByteArrayResource(file.getBytes()) {
            @Override
            public String getFilename() {
                return safeName;
            }
        }, partHeaders));
        form.add("overwrite", "false");

        JsonNode response = comfyClient.post()
                .uri("/upload/image")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form)
                .retrieve()
                .body(JsonNode.class);

        String filename = response == null ? "" : response.path("name").asText("");
        if (filename.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "ComfyUI did not accept the uploaded photo.");
        }

        String subfolder = response.path("subfolder").asText("");
        return subfolder.isBlank() ? filename : subfolder + "/" + filename;
    }

    private void addImageToImageNodes(ObjectNode workflow, String filename) {
        ObjectNode loadImage = objectMapper.createObjectNode();
        ObjectNode loadInputs = objectMapper.createObjectNode();
        loadInputs.put("image", filename);
        loadImage.set("inputs", loadInputs);
        loadImage.put("class_type", "LoadImage");
        workflow.set("11", loadImage);

        ObjectNode encode = objectMapper.createObjectNode();
        ObjectNode encodeInputs = objectMapper.createObjectNode();
        encodeInputs.set("pixels", link("11", 0));
        encodeInputs.set("vae", link("1", 2));
        encode.set("inputs", encodeInputs);
        encode.put("class_type", "VAEEncode");
        workflow.set("12", encode);

        ObjectNode samplerInputs = (ObjectNode) workflow.path("8").path("inputs");
        samplerInputs.set("latent_image", link("12", 0));
        // Lower denoise keeps more of the original photo while applying the requested edit.
        samplerInputs.put("denoise", 0.40);
    }

    private ArrayNode link(String nodeId, int outputIndex) {
        ArrayNode link = objectMapper.createArrayNode();
        link.add(nodeId).add(outputIndex);
        return link;
    }

    private void setPrompt(ObjectNode workflow, String nodeId, String text) {
        JsonNode inputs = workflow.path(nodeId).path("inputs");
        if (!(inputs instanceof ObjectNode inputsObject)) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "The ComfyUI workflow is missing prompt node " + nodeId + ".");
        }
        inputsObject.put("text", text);
    }

    private ObjectNode loadWorkflow() throws IOException {
        ClassPathResource resource = new ClassPathResource("comfyui/workflow.json");
        try (InputStream input = resource.getInputStream()) {
            return (ObjectNode) objectMapper.readTree(input);
        }
    }

    private byte[] runWorkflow(ObjectNode workflow)
            throws InterruptedException {
        ObjectNode queueRequest = objectMapper.createObjectNode();
        queueRequest.set("prompt", workflow);
        queueRequest.put("client_id", UUID.randomUUID().toString());

        JsonNode queueResponse = comfyClient.post()
                .uri("/prompt")
                .contentType(MediaType.APPLICATION_JSON)
                .body(queueRequest)
                .retrieve()
                .body(JsonNode.class);

        String promptId = queueResponse == null
                ? "" : queueResponse.path("prompt_id").asText("");
        if (promptId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "ComfyUI did not accept the generation request.");
        }
        return waitForImage(promptId);
    }

    private byte[] waitForImage(String promptId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofMinutes(4).toNanos();
        while (System.nanoTime() < deadline) {
            JsonNode history = comfyClient.get()
                    .uri("/history/{promptId}", promptId)
                    .retrieve()
                    .body(JsonNode.class);

            if (history != null) {
                JsonNode outputs = history.path(promptId).path("outputs");
                Iterator<Map.Entry<String, JsonNode>> nodes = outputs.properties().iterator();
                while (nodes.hasNext()) {
                    JsonNode images = nodes.next().getValue().path("images");
                    if (images.isArray() && !images.isEmpty()) {
                        JsonNode info = images.get(0);
                        return downloadImage(
                                info.path("filename").asText(),
                                info.path("subfolder").asText(""),
                                info.path("type").asText("output"));
                    }
                }
            }
            Thread.sleep(1000);
        }
        throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT,
                "ComfyUI is taking too long. Please try again.");
    }

    private byte[] downloadImage(String filename, String subfolder, String type) {
        URI imageUri = UriComponentsBuilder.fromUriString(COMFY_URL)
                .path("/view")
                .queryParam("filename", filename)
                .queryParam("subfolder", subfolder)
                .queryParam("type", type)
                .build().encode().toUri();

        byte[] image = comfyClient.get().uri(imageUri).retrieve().body(byte[].class);
        if (image == null || image.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "ComfyUI finished but did not return an image.");
        }
        return image;
    }

    private ResponseEntity<byte[]> pngResponse(byte[] image, String filename) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + filename + "\"")
                .body(image);
    }

    private ResponseStatusException comfyError(Exception exception) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "Could not connect to ComfyUI. Make sure it is running at " + COMFY_URL + ".",
                exception);
    }

    public record ImageGenerationRequest(String prompt, String negativePrompt) {}
}
