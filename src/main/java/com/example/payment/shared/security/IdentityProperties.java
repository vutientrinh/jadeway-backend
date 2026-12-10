package com.example.payment.shared.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "payment.security")
public class IdentityProperties {
  @Valid private final Jwt jwt = new Jwt();
  @Valid private final Login login = new Login();
  private final Google google = new Google();
  private final BootstrapAdmin bootstrapAdmin = new BootstrapAdmin();

  @Getter
  @Setter
  public static class Jwt {
    @NotBlank
    @Size(min = 32, message = "must be at least 32 characters for HS256")
    private String secret;

    @NotBlank private String issuer = "payment-service";
    @NotBlank private Duration accessTokenTtl = Duration.ofMinutes(15);
    @NotBlank private Duration refreshTokenTtl = Duration.ofDays(30);
  }

  @Getter
  @Setter
  public static class Login {
    @Min(1)
    private int maxFailedAttempts = 5;

    @NotNull private Duration lockDuration = Duration.ofMinutes(15);
  }

  @Getter
  @Setter
  public static class Google {
    private String clientId;
  }

  @Getter
  @Setter
  public static class BootstrapAdmin {
    private String phone = "";
    private String password = "";
  }
}
