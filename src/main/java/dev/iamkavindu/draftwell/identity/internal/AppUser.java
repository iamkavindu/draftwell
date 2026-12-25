package dev.iamkavindu.draftwell.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "app_user")
class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String provider;

    @Column(nullable = false)
    private String subject;

    private String email;

    protected AppUser() {}

    AppUser(String provider, String subject, String email) {
        this.provider = provider;
        this.subject = subject;
        this.email = email;
    }

    UUID getId() {
        return id;
    }

    String getEmail() {
        return email;
    }
}
