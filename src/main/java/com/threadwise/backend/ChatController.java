package com.threadwise.backend;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.security.core.Authentication;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ChatController {

    private final ChatClient chatClient;
    private final ConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;

    private final Map<String, Object> conversationLocks =
            new ConcurrentHashMap<>();

    public ChatController(
            ChatClient.Builder builder,
            ConversationRepository conversationRepository,
            ChatMessageRepository messageRepository
    ) {
        this.chatClient = builder.build();
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
    }

    @PostMapping("/api/chat")
    public ChatResponse chat(
            @Valid @RequestBody ChatRequest request,
            Authentication authentication
    ) {
        String conversationId = request.conversationId();
        String userText = request.message().trim();

        Object lock = conversationLocks.computeIfAbsent(
                conversationId,
                id -> new Object()
        );

        synchronized (lock) {
            return generateAndSaveReply(
                    conversationId,
                    userText,
                    authentication.getName()
            );
        }
    }

    private ChatResponse generateAndSaveReply(
            String conversationId,
            String userText,
            String ownerEmail
    ) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .map(existing -> {
                    if (!ownerEmail.equalsIgnoreCase(existing.getOwnerEmail())) {
                        throw notFound();
                    }
                    return existing;
                })
                .orElseGet(() -> new Conversation(
                        conversationId,
                        createTitle(userText),
                        ownerEmail
                ));

        List<ChatMessage> savedMessages =
                messageRepository
                        .findByConversationIdOrderByCreatedAtAsc(
                                conversationId
                        );

        List<Message> aiHistory = new ArrayList<>();

        for (ChatMessage savedMessage : savedMessages) {
            if ("USER".equals(savedMessage.getRole())) {
                aiHistory.add(
                        new UserMessage(savedMessage.getContent())
                );
            } else {
                aiHistory.add(
                        new AssistantMessage(savedMessage.getContent())
                );
            }
        }

        aiHistory.add(new UserMessage(userText));

        String reply = chatClient.prompt()
                .messages(aiHistory)
                .call()
                .content();

        conversation.updateTime();
        conversationRepository.save(conversation);

        messageRepository.save(
                new ChatMessage(
                        conversation,
                        "USER",
                        userText
                )
        );

        messageRepository.save(
                new ChatMessage(
                        conversation,
                        "ASSISTANT",
                        reply
                )
        );

        return new ChatResponse(reply);
    }

    @GetMapping("/api/conversations")
    public List<ConversationSummary> getConversations(Authentication authentication) {
        return conversationRepository
                .findAllByOwnerEmailIgnoreCaseOrderByUpdatedAtDesc(authentication.getName())
                .stream()
                .map(conversation -> new ConversationSummary(
                        conversation.getId(),
                        conversation.getTitle()
                ))
                .toList();
    }
    @DeleteMapping("/api/conversations/{conversationId}")
@Transactional
public void deleteConversation(
        @PathVariable String conversationId,
        Authentication authentication
) {
    Conversation conversation = requireOwnedConversation(conversationId, authentication.getName());
    messageRepository.deleteByConversationId(conversation.getId());
    conversationRepository.delete(conversation);
    conversationLocks.remove(conversationId);
}

    @GetMapping("/api/conversations/{conversationId}/messages")
    public List<MessageResponse> getMessages(
            @PathVariable String conversationId,
            Authentication authentication
    ) {
        Conversation conversation = requireOwnedConversation(conversationId, authentication.getName());
        return messageRepository
                .findByConversationIdOrderByCreatedAtAsc(
                        conversation.getId()
                )
                .stream()
                .map(message -> new MessageResponse(
                        message.getId(),
                        message.getRole().toLowerCase(),
                        message.getContent()
                ))
                .toList();
    }

    private Conversation requireOwnedConversation(String id, String ownerEmail) {
        return conversationRepository.findByIdAndOwnerEmailIgnoreCase(id, ownerEmail)
                .orElseThrow(ChatController::notFound);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation was not found.");
    }

    private String createTitle(String message) {
        if (message.length() <= 45) {
            return message;
        }

        return message.substring(0, 42) + "...";
    }

    public record ChatRequest(
            @NotBlank String message,
            @NotBlank String conversationId
    ) {
    }

    public record ChatResponse(String reply) {
    }

    public record ConversationSummary(
            String id,
            String title
    ) {
    }

    public record MessageResponse(
            Long id,
            String role,
            String text
    ) {
    }
}
