package com.threadwise.backend;

import jakarta.persistence.Entity;
import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "conversations")
public class Conversation {

    @Id
    private String id;

    private String title;

    @Column(name = "owner_email", length = 320)
    private String ownerEmail;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    protected Conversation() {
    }

    public Conversation(String id, String title) {
        this(id, title, null);
    }

    public Conversation(String id, String title, String ownerEmail) {
        this.id = id;
        this.title = title;
        this.ownerEmail = ownerEmail;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    public void updateTime() {
        this.updatedAt = LocalDateTime.now();
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getOwnerEmail() {
        return ownerEmail;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
