package com.threadwise.backend;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationRepository
        extends JpaRepository<Conversation, String> {

    List<Conversation> findAllByOrderByUpdatedAtDesc();
    List<Conversation> findAllByOwnerEmailIgnoreCaseOrderByUpdatedAtDesc(String ownerEmail);
    Optional<Conversation> findByIdAndOwnerEmailIgnoreCase(String id, String ownerEmail);
}
