package com.hookrelay.entity;

import com.hookrelay.enums.EventType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(
        name = "webhook_endpoints",
        indexes = {
                @Index(name = "idx_webhook_endpoints_active", columnList = "active")
        }
)
public class WebhookEndpoint extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "url", nullable = false, length = 1024)
    private String url;

    @Column(name = "secret_key", nullable = false, length = 256)
    private String secretKey;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "webhook_endpoint_events",
            joinColumns = @JoinColumn(name = "endpoint_id"),
            uniqueConstraints = @UniqueConstraint(
                    name = "uq_endpoint_event_type",
                    columnNames = {"endpoint_id", "event_type"}
            )
    )
    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 64)
    private Set<EventType> subscribedEvents = new HashSet<>();

    @Column(name = "active", nullable = false)
    private boolean active = true;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public Set<EventType> getSubscribedEvents() {
        return subscribedEvents;
    }

    public void setSubscribedEvents(Set<EventType> subscribedEvents) {
        this.subscribedEvents = subscribedEvents != null ? new HashSet<>(subscribedEvents) : new HashSet<>();
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
