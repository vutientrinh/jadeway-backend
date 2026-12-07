package com.example.payment.customer.domain;

import com.example.payment.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name = "users")
public class UserEntity extends BaseEntity {
  private String firstName;
  private String lastName;

  @Column(unique = true)
  private String email;

  @Column(unique = true)
  private String phoneNumber;

  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private UserStatus status = UserStatus.ACTIVE;

  @Column(nullable = false)
  private int failedLoginCount;

  private LocalDateTime lockedUntil;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
  @Column(name = "role", nullable = false, length = 32)
  @Enumerated(EnumType.STRING)
  private Set<Role> roles = new HashSet<>();

  public boolean isLocked(LocalDateTime now) {
    return lockedUntil != null && lockedUntil.isAfter(now);
  }

  public void recordFailedLoginCount(LocalDateTime now, int maxAttempts, Duration lockDuration) {
    failedLoginCount++;
    if (failedLoginCount >= maxAttempts) {
      failedLoginCount = 0;
      lockedUntil = now.plus(lockDuration);
    }
  }

  public void recordSuccessfulLogin() {
    failedLoginCount = 0;
    lockedUntil = null;
  }

  public String fullName() {
    return Stream.of(firstName, lastName)
        .filter(part -> part != null && !part.isBlank())
        .collect(Collectors.joining(" "));
  }
}
