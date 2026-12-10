# API docs guide: Scalar (springdoc-openapi)

> Lead, 2026-12-09; **rewritten 2026-12-10** after BA review TASK-056 (A-01 to A-20).
> This is ROADMAP step **C**, half an evening to one evening.
>
> **Do it after:**
> - step A, `schema-switch-guide.md`;
> - auth **stage 2**, step B. That stage writes `SecurityConfiguration` with the docs permits and the `/api` prefix. Before it, the security starter in `pom.xml` locks every page, so nothing in this guide can be checked.
>
> **Goal:** the frontend team opens one page, sees every endpoint with its request, response and errors, signs in, and calls the real API **without reading Java code**.

## 0. The big picture

```
your controllers + DTOs + annotations
        │  springdoc reads them at startup
        ▼
/v3/api-docs            ← OpenAPI 3 JSON (the contract, machine-readable)
   ├── /scalar          ← Scalar: reader + "Test request" panel + code snippets (the FE page)
   └── npx openapi-typescript → frontend/src/api/schema.generated.d.ts   (FE dev, stage 7)
```

You don't write the spec by hand. springdoc builds it from your code. Annotations only add what code can't say: descriptions, examples, which errors happen, which header is required.

**Where things live after auth stage 2.4:**
- our endpoints are under `/api/...`;
- the docs stay at the root: `/v3/api-docs` and `/scalar`;
- actuator also stays at the root.

**Versions.**
- springdoc **3.1.1** is built on Spring Boot **4.1.0**, the same as `pom.xml`.
- springdoc 3.2.0 needs Boot 4.1.2, and 3.2.1 needs Boot 4.2.
- When you upgrade Spring Boot, take the springdoc release built on that Boot version. Its parent version is in `springdoc-openapi-<v>.pom` on Maven Central.

**Port:** `.\mvnw.cmd spring-boot:run` serves **8080**; docker compose maps it to **8081**. The checks below use 8081.

| Stage | You build | Check |
|---|---|---|
| 0 | Money goes out as a string (Jackson) | `"unitPrice":"120000"` |
| 1 | Dependency | app starts |
| 2 | Settings | `/scalar` opens |
| 3 | `OpenApiConfig`: title, servers, JWT bearer auth | auth box in Scalar |
| 4 | Security: nothing to do (auth stage 2.3 has it) | pages open; the API still needs a token |
| 5 | Describe the API: errors, money, public endpoints, idempotency | Scalar shows errors and examples |
| 6 | Tags by audience, in a fixed order | Scalar sidebar grouped |
| 7 | FE types from the spec (FE dev, TASK-055) | `schema.generated.d.ts` |
| 8 | Test + profile rules | `mvnw test` |
| 9 | Compare the spec with the inventory | a short list in `DONE.md` |

Paths below are relative to `src/main/java/com/example/payment/` unless they start with `src/` or `pom`.

---

# Stage 0: money as a string (decision G5)

The contract says money is a whole-VND **string** (`"120000"`). JavaScript numbers lose precision above 2^53, and a string also keeps a later decimal currency safe. Today `BigDecimal` goes out as a JSON number, so the docs would lie. Fix the output first.

`shared/api/MoneyJsonConfig.java`

```java
package com.example.payment.shared.api;

import java.math.BigDecimal;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;

/** Every BigDecimal in a response is written as a plain string: 120000 -> "120000". */
@Configuration
public class MoneyJsonConfig {

  @Bean
  SimpleModule moneyAsStringModule() {
    return new SimpleModule("money-as-string").addSerializer(BigDecimal.class, new PlainString());
  }

  static final class PlainString extends StdSerializer<BigDecimal> {
    PlainString() {
      super(BigDecimal.class);
    }

    @Override
    public void serialize(BigDecimal value, JsonGenerator gen, SerializationContext context) {
      // toPlainString, not toString: 1.2E+5 must never reach a client
      gen.writeString(value.toPlainString());
    }
  }
}
```

- Spring Boot 4 registers every `JacksonModule` bean (`SimpleModule` is one) on its `JsonMapper`, so no other wiring is needed.
- Requests keep working with both `"120000"` and `120000`, because Jackson reads a string into a `BigDecimal`.
- Kafka payloads use the same `JsonMapper`, so event amounts become strings too. The consumer reads them back into `BigDecimal`, so nothing breaks. Your integration tests prove it in stage 0's check.

### ✅ Stage 0 check
- `.\mvnw.cmd test` is green, including the two Kafka integration tests.
- With a token: `curl.exe -s http://localhost:8081/api/product -H "Authorization: Bearer <token>"` shows `"unitPrice":"120000"` with quotes.

---

# Stage 1: dependency

`pom.xml`, inside `<properties>`:

```xml
<springdoc.version>3.1.1</springdoc.version>
```

`pom.xml`, inside `<dependencies>`:

```xml
<!-- Scalar page; it also brings springdoc-openapi-starter-webmvc-api, which serves /v3/api-docs -->
<dependency>
    <groupId>org.springdoc</groupId>
    <artifactId>springdoc-openapi-starter-webmvc-scalar</artifactId>
    <version>${springdoc.version}</version>
</dependency>
```

- Imports in later stages start with `io.swagger.v3.oas…`. That is the OpenAPI **annotation and model** library (swagger-core), which springdoc uses for every UI. It is not Swagger UI; no Swagger page is added.
- `scalar.js` is inside the jar, so the page needs no CDN.

### ✅ Stage 1 check
`.\mvnw.cmd -q compile` passes and the app starts.

---

# Stage 2: settings

`src/main/resources/application.properties`:

```properties
# --- API docs ---
# On by default (local + demo VPS). prod sets API_DOCS_ENABLED=false (stage 8).
springdoc.api-docs.enabled=${API_DOCS_ENABLED:true}
springdoc.api-docs.path=/v3/api-docs
scalar.enabled=${API_DOCS_ENABLED:true}
scalar.path=/scalar
# Only document our own code, not actuator or framework endpoints
springdoc.packages-to-scan=com.example.payment
springdoc.show-actuator=false
# Stable key order in the JSON, so spec diffs stay small
springdoc.writer-with-order-by-keys=true
```

### ✅ Stage 2 check
Open `http://localhost:8081/scalar`: the page loads and lists your controllers. Every path starts with `/api/`.

---

# Stage 3: `shared/api/OpenApiConfig.java`

```java
package com.example.payment.shared.api;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.math.BigDecimal;
import java.util.List;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

  public static final String BEARER = "bearerAuth";

  static {
    // Matches stage 0: every BigDecimal is documented as a string. One rule instead of an
    // annotation on every money field, which is easy to forget.
    SpringDocUtils.getConfig()
        .replaceWithSchema(
            BigDecimal.class,
            new StringSchema().description("Whole VND, no decimals").example("120000"));
  }

  @Bean
  OpenAPI jadewayOpenApi(@Value("${payment.api-docs.server-url:}") String serverUrl) {
    OpenAPI api =
        new OpenAPI()
            .info(
                new Info()
                    .title("Jadeway API")
                    .version("v1")
                    .description(
                        """
                        Backend for the Jadeway web and app.

                        **Sign in:** call `POST /api/auth/login`, copy `accessToken`, and paste it in
                        the Authentication box (Bearer) at the top of Scalar. Tokens live 15 minutes;
                        use `POST /api/auth/refresh` for a new one.

                        **Rules for every endpoint:** ids are UUID strings, money is a whole-VND
                        **string** (`"120000"`), times are ISO-8601 UTC, lists are paged (`page` from
                        0, `size` ≤ 100), errors are `application/problem+json`, and money POSTs need
                        an `Idempotency-Key` header.
                        """))
            // Every endpoint needs the bearer token; public endpoints opt out (stage 5.4).
            .components(
                new Components()
                    .addSecuritySchemes(
                        BEARER,
                        new SecurityScheme()
                            .type(SecurityScheme.Type.HTTP)
                            .scheme("bearer")
                            .bearerFormat("JWT")))
            .addSecurityItem(new SecurityRequirement().addList(BEARER));
    // Behind Caddy on the VPS the browser must call https://<domain>, not the container address.
    if (!serverUrl.isBlank()) {
      api.servers(List.of(new Server().url(serverUrl).description("this environment")));
    }
    return api;
  }
}
```

Add to `application.properties` (empty locally; the VPS sets it, e.g. `https://<your-domain>`):

```properties
payment.api-docs.server-url=${API_DOCS_SERVER_URL:}
```

### ✅ Stage 3 check
Scalar shows "Jadeway API v1", the description, and an Authentication box with Bearer. Money fields show `string` with example `120000`.

---

# Stage 4: security (already done)

Auth stage 2.3 already permits `/v3/api-docs/**`, `/scalar/**` and `/error`. Stage 2.4 keeps the docs pages at the root. Nothing to add.

### ✅ Stage 4 check
- `/scalar` opens without a token.
- In Scalar, `GET /api/orders` without a token → 401.
- Once auth stage 4 exists: log in, paste the token, and try again → 200.

---

# Stage 5: describe the API (the part the FE reads)

Apply these rules to every controller you touch from now on, and to the four existing controllers now.

### 5.1 One tag per controller, one summary per endpoint

Today's types, after step A:

```java
@Tag(name = ApiTags.ADMIN_LEGACY)
@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {

  @Operation(summary = "Get one order")
  @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
  @GetMapping("/{id}")
  public ResponseEntity<OrderResponse> getOrder(@PathVariable UUID id) { /* unchanged */ }

  @Operation(summary = "Create an order")
  @ApiResponse(responseCode = "201", description = "Created")
  @PostMapping
  public ResponseEntity<Void> createOrder(@Valid @RequestBody CreateOrderRequest r) { /* unchanged */ }
}
```

Imports:
- `io.swagger.v3.oas.annotations.Operation`;
- `io.swagger.v3.oas.annotations.tags.Tag`;
- `io.swagger.v3.oas.annotations.responses.ApiResponse`. This is the **annotation**. Stage 5.2 uses the **model** class of the same name, written with its full package so the two never mix.

401 and 403 are added to every protected operation by 5.2. You only write the errors that are specific to the endpoint.

### 5.2 Errors once, reused everywhere: `shared/api/ProblemResponses.java`

springdoc does **not** create a `ProblemDetail` schema from your `@ControllerAdvice`: none of your handlers has `@ResponseStatus`. So the schema is defined here, with the shape of `api-contract.md` item 2.

```java
package com.example.payment.shared.api;

import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;

/** Shared error responses: defined once, then referenced by name. */
@Configuration
public class ProblemResponses {

  private static final String PROBLEM_JSON = "application/problem+json";

  @Bean
  OpenApiCustomizer problemSchemaAndResponses() {
    return api -> {
      Schema<?> fieldError =
          new ObjectSchema()
              .addProperty("field", new StringSchema())
              .addProperty("message", new StringSchema());
      Schema<?> problem =
          new ObjectSchema()
              .addProperty("type", new StringSchema().example("about:blank"))
              .addProperty("title", new StringSchema().example("Unprocessable Content"))
              .addProperty("status", new IntegerSchema().example(422))
              .addProperty("detail", new StringSchema().example("Insufficient balance."))
              .addProperty("instance", new StringSchema())
              .addProperty("code", new StringSchema().description("Stable error code, when there is one"))
              .addProperty("fieldErrors", new ArraySchema().items(fieldError))
              .required(List.of("title", "status"));
      var components = api.getComponents();
      components.addSchemas("Problem", problem);

      Content content =
          new Content()
              .addMediaType(
                  PROBLEM_JSON,
                  new MediaType().schema(new Schema<>().$ref("#/components/schemas/Problem")));
      add(api, "BadRequest", "Invalid input (see fieldErrors)", content);
      add(api, "Unauthorized", "No token, or the token expired", content);
      add(api, "Forbidden", "Your role may not do this", content);
      add(api, "NotFound", "Not found (or not yours)", content);
      add(api, "Conflict", "State conflict, or Idempotency-Key reused with another body", content);
      add(api, "BusinessRule", "Business rule broken (e.g. insufficient funds)", content);
      add(api, "Locked", "Account locked after wrong passwords", content);
      add(api, "TooMany", "Rate limit, or OTP resent too soon", content);
    };
  }

  /** 401/403 on every protected operation; 400 on every write. Endpoints add the rest. */
  @Bean
  OperationCustomizer standardErrors() {
    return (operation, handlerMethod) -> {
      ApiResponses responses = operation.getResponses();
      boolean isPublic = operation.getSecurity() != null && operation.getSecurity().isEmpty();
      if (!isPublic) {
        responses.putIfAbsent("401", ref("Unauthorized"));
        responses.putIfAbsent("403", ref("Forbidden"));
      }
      if (!handlerMethod.hasMethodAnnotation(GetMapping.class)) {
        responses.putIfAbsent("400", ref("BadRequest"));
      }
      return operation;
    };
  }

  private static void add(
      io.swagger.v3.oas.models.OpenAPI api, String name, String description, Content content) {
    api.getComponents()
        .addResponses(
            name,
            new io.swagger.v3.oas.models.responses.ApiResponse()
                .description(description)
                .content(content));
  }

  static io.swagger.v3.oas.models.responses.ApiResponse ref(String name) {
    return new io.swagger.v3.oas.models.responses.ApiResponse()
        .$ref("#/components/responses/" + name);
  }
}
```

**Do not** add `@ResponseStatus` to your exception handlers just for the docs. springdoc would then attach every error to every operation.

### 5.3 Ids, money and examples on DTOs

```java
public record OrderItemResponse(
    @Schema(example = "0190b6c8-3f2a-7c41-9a1e-5d2b8c7f4e10") UUID productId,
    @Schema(example = "2") Integer quantity,
    BigDecimal price) {}  // documented as a string by stage 3, no annotation needed
```

- `UUID` is documented as `string` with `format: uuid` automatically.
- Enums are listed automatically. Add `@Schema(description = …)` only when a value needs explaining.
- Requests: required fields come free from `@NotNull` / `@NotBlank`, because springdoc reads Bean Validation.
- Pages: until B0b there is no `PageResponse`. When B0b adds it, document `page` (default 0) and `size` (default 20, max 100) with `@Parameter`.

### 5.4 Public endpoints: no auth required

```java
@SecurityRequirements // empty = public; removes the global bearer requirement for this endpoint
@Operation(summary = "Sign in")
@PostMapping("/login")
```

Import `io.swagger.v3.oas.annotations.security.SecurityRequirements`. Use it on every `/auth/*` endpoint and on the public `GET /product` endpoints. Stage 5.2 then skips 401 and 403 for them.

### 5.5 `Idempotency-Key` header: an annotation instead of copy-paste

`shared/api/Idempotent.java`:

```java
package com.example.payment.shared.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a money POST: the client must send an Idempotency-Key header (B0b enforces it). */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Idempotent {}
```

Add to `ProblemResponses`:

```java
  @Bean
  OperationCustomizer idempotencyHeader() {
    return (operation, handlerMethod) -> {
      if (handlerMethod.hasMethodAnnotation(Idempotent.class)) {
        operation.addParametersItem(
            new io.swagger.v3.oas.models.parameters.HeaderParameter()
                .name("Idempotency-Key")
                .required(true)
                .description(
                    "1-255 characters, unique per action (a UUID is recommended). The same key"
                        + " with the same body replays the first answer.")
                .schema(new StringSchema().minLength(1).maxLength(255)));
        operation.getResponses().putIfAbsent("400", ref("BadRequest"));
        operation.getResponses().putIfAbsent("409", ref("Conflict"));
      }
      return operation;
    };
  }
```

- **No `format: uuid`.** The app falls back to a non-UUID key on devices without `crypto.randomUUID` (`apps/src/lib/idempotency.ts`), and a strict format would reject those keys. Contract item 7 says "opaque string, 1–255".
- Put `@Idempotent` on `POST /payments` now. Later it goes on top-up, transfer, checkout and the other money POSTs.
- The B0b filter reads **the same annotation**, so the docs and the check can never disagree.
- The web P0 payment form gets the header in TASK-055.

### ✅ Stage 5 check
`.\mvnw.cmd spotless:apply` first, because the long lines above need formatting. Then, in Scalar:
- each controller has a summary per endpoint;
- `GET /api/orders/{id}` lists 401, 403 and 404, and the 404 opens the `Problem` schema;
- `POST /api/payments` shows the `Idempotency-Key` header, plus 400 and 409;
- money fields are `string`;
- `/api/auth/login` (after auth stage 4) shows "no auth required".

---

# Stage 6: tags by audience, in a fixed order

Scalar groups endpoints by **tag** in its sidebar. springdoc builds the tag list through a `HashSet`, so the order is random. Scalar's only built-in sort is alphabetical (Admin, Common, Dev, Seller, Shopper). So set the order yourself, once, after springdoc has built the spec.

`shared/api/ApiTags.java`, the only place where tag names are written:

```java
package com.example.payment.shared.api;

import io.swagger.v3.oas.models.tags.Tag;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Tag names by audience, in sidebar order. Never type a tag name in a controller. */
@Configuration
public class ApiTags {
  // Common: every client
  public static final String COMMON_AUTH = "Common - Auth";
  public static final String COMMON_PROFILE = "Common - Profile";
  public static final String COMMON_UPLOADS = "Common - Uploads";
  // Shopper
  public static final String SHOPPER_CATALOG = "Shopper - Catalog";
  public static final String SHOPPER_CART = "Shopper - Cart and checkout";
  public static final String SHOPPER_ORDERS = "Shopper - Orders";
  public static final String SHOPPER_RETURNS = "Shopper - Returns";
  public static final String SHOPPER_WALLET = "Shopper - Wallet";
  public static final String SHOPPER_NOTIFICATIONS = "Shopper - Notifications";
  // Seller
  public static final String SELLER_ONBOARDING = "Seller - Onboarding";
  public static final String SELLER_PRODUCTS = "Seller - Products";
  public static final String SELLER_ORDERS = "Seller - Orders";
  public static final String SELLER_RETURNS = "Seller - Returns";
  // Admin
  public static final String ADMIN_MARKETPLACE = "Admin - Marketplace";
  public static final String ADMIN_BANKING = "Admin - Banking";
  public static final String ADMIN_LEGACY = "Admin - P0 legacy";
  // Bank-sim and dev tools
  public static final String BANK_SIM = "Bank-sim";
  public static final String DEV = "Dev - Simulators";

  private static final List<Tag> ORDER =
      List.of(
          new Tag().name(COMMON_AUTH).description("Register, login, refresh, logout, OTP"),
          new Tag().name(COMMON_PROFILE).description("/me, addresses, KYC"),
          new Tag().name(COMMON_UPLOADS).description("Presigned uploads (T8b)"),
          new Tag().name(SHOPPER_CATALOG).description("Public browse, search, campaigns"),
          new Tag().name(SHOPPER_CART),
          new Tag().name(SHOPPER_ORDERS),
          new Tag().name(SHOPPER_RETURNS),
          new Tag().name(SHOPPER_WALLET).description("Wallet, top-ups, transfers, statement"),
          new Tag().name(SHOPPER_NOTIFICATIONS),
          new Tag().name(SELLER_ONBOARDING),
          new Tag().name(SELLER_PRODUCTS),
          new Tag().name(SELLER_ORDERS),
          new Tag().name(SELLER_RETURNS),
          new Tag().name(ADMIN_MARKETPLACE).description("Sellers, moderation, categories, returns, customers"),
          new Tag().name(ADMIN_BANKING).description("Ledger, wallets, settings, audit"),
          new Tag().name(ADMIN_LEGACY).description("P0 learning module: customers, products, orders, payments, outbox events"),
          new Tag().name(BANK_SIM).description("Simulated bank (separate module, G28)"),
          new Tag().name(DEV).description("Dev-only simulators; off in prod"));

  /** Runs after springdoc built the spec: keep only used tags, in ORDER. */
  @Bean
  OpenApiCustomizer orderedTags() {
    return api -> {
      var used =
          api.getPaths().values().stream()
              .flatMap(path -> path.readOperations().stream())
              .flatMap(op -> op.getTags() == null ? java.util.stream.Stream.empty() : op.getTags().stream())
              .collect(java.util.stream.Collectors.toSet());
      api.setTags(ORDER.stream().filter(tag -> used.contains(tag.getName())).toList());
    };
  }
}
```

- The names use ASCII ` - `, not `·`, so the generated TypeScript and the URLs Scalar makes stay plain.
- The groups follow `plan/api-inventory.md` §1.1–1.11. Auth and profile are "Common", because seller and admin developers use them too.
- No `GroupedOpenApi`: groups split the spec into several files, and the Scalar page and the FE types read one spec.

Today use `@Tag(name = ApiTags.ADMIN_LEGACY)` on the four P0 controllers, and `@Tag(name = ApiTags.COMMON_AUTH)` and `COMMON_PROFILE` on the auth controllers once they exist.

### ✅ Stage 6 check
The Scalar sidebar shows the tags in the declared order, and only the tags that have endpoints.

---

# Stage 7: FE types from the spec (FE dev, TASK-055; you only check)

`frontend/src/api/schema.d.ts` is **hand-written** today (the provisional TASK-012 contract), and 10 feature files import it through `client.ts`. Generating over it breaks the web build. So:

- The generated file has its own name: `frontend/src/api/schema.generated.d.ts`.
- The FE dev adds the script and moves the imports **when the backend matches the contract** (after step E, B0b). That work is in TASK-055.

```json
"api:types": "openapi-typescript http://localhost:8081/v3/api-docs -o src/api/schema.generated.d.ts"
```

This works the same in PowerShell and bash. For the VPS spec:

```powershell
npx openapi-typescript https://<domain>/v3/api-docs -o src/api/schema.generated.d.ts
```

- `openapi-typescript` is already in `frontend/package.json`, but the file was never generated.
- The types come from the local or demo spec, or from the CI artifact. Prod has docs off.
- One spec means the FE types include admin and `/dev` operations too. That is fine: a type is not access.

### ✅ Stage 7 check
- `npm run api:types` writes the file.
- A money field is typed `string`, and an id is typed `string`.
- `npm run build` is still green, because nothing imports the generated file yet.

---

# Stage 8: a test, and the profile rules

`src/test/java/com/example/payment/shared/api/OpenApiDocsTest.java`:

```java
package com.example.payment.shared.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.payment.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OpenApiDocsTest {

  @Autowired MockMvc mvc;

  @Test
  void specIsPublicAndDescribesOurApi() throws Exception {
    mvc.perform(get("/v3/api-docs")) // no token: the page is permitted
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.info.title").value("Jadeway API"))
        .andExpect(jsonPath("$.paths['/api/orders']").exists())
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
        .andExpect(jsonPath("$.components.schemas.Problem").exists())
        .andExpect(jsonPath("$.tags[0].name").value(ApiTags.ADMIN_LEGACY)); // only tag used today
  }

  @Test
  void scalarPageIsServed() throws Exception {
    mvc.perform(get("/scalar")).andExpect(status().isOk());
  }
}
```

**Profiles (decision G35)**
- **Local and the demo VPS:** Scalar on. The FE team uses `https://<domain>/scalar`. Set `API_DOCS_SERVER_URL=https://<domain>` there (stage 3).
  - The page is **public on purpose** on the demo: it holds no data, and every API call still needs a token.
  - If you want it hidden, add Caddy basic auth on `/scalar*` and `/v3/api-docs*` in T2.
- **prod** (later): `API_DOCS_ENABLED=false`.

**Optional (T2 CI):** the CI job saves `/v3/api-docs` as an artifact, so a PR shows API changes as a JSON diff.

### ✅ Stage 8 check
- `.\mvnw.cmd test` is green.
- With `API_DOCS_ENABLED=false`, `/scalar` returns **404**, not 401. That works only because auth stage 2.3 permits `/error`.

---

# Stage 9: compare the spec with the inventory (5 minutes)

```powershell
curl.exe -s http://localhost:8081/v3/api-docs | npx --yes json -k paths
```

If `npx json` is not available, open the JSON and look at the `paths` object.

Tick each path in `plan/api-inventory.md` §1.5 (P0 legacy). Write the differences in `DONE.md`, for example `/product` vs `/products` and the missing `/payments/summary`. B0b fixes them. Repeat this at the end of every business step.

---

## Done checklist
- [ ] Money goes out as a string (stage 0), and the Kafka tests are still green
- [ ] `/scalar` opens locally and, after T2, on the VPS
- [ ] Bearer auth works in Scalar; public endpoints show "no auth required"
- [ ] Every controller has a tag and summaries; 401/403/400 come from the customizer; `Problem` is in the schemas
- [ ] `@Idempotent` endpoints show the header and 409
- [ ] Tags appear in the `ApiTags` order
- [ ] `OpenApiDocsTest` green; docs off → 404
- [ ] Spec vs inventory differences written in `DONE.md`

From now on, **every guide's endpoint code includes its annotations** (tag, summary, specific errors, examples), so the docs grow with the API.
