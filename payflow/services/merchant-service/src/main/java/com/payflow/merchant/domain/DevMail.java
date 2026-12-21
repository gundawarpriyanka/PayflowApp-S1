package com.payflow.merchant.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** Simulated outgoing e-mail (dev mode only – no real e-mail is sent in Stage I). */
@Entity
@Table(name = "dev_mailbox")
public class DevMail {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "to_email", nullable = false, length = 320)
    private String toEmail;
    @Column(nullable = false, length = 300)
    private String subject;
    @Column(nullable = false, columnDefinition = "text")
    private String body;
    @Column(length = 1000)
    private String link;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected DevMail() {}

    public DevMail(String toEmail, String subject, String body, String link, Instant now) {
        this.toEmail = toEmail;
        this.subject = subject;
        this.body = body;
        this.link = link;
        this.createdAt = now;
    }

    public Long getId() { return id; }
    public String getToEmail() { return toEmail; }
    public String getSubject() { return subject; }
    public String getBody() { return body; }
    public String getLink() { return link; }
    public Instant getCreatedAt() { return createdAt; }
}
