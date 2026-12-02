# AGENTS.md — registry-rest-api

## Project Overview

**registry-rest-api** is a Java 21 / Spring Boot 4.1.x REST microservice that provides dynamic,
metadata-driven REST APIs for the Data Factory. It loads database metadata at startup from a 
PostgreSQL registry schema and exposes auto-generated CRUD and search endpoints. The service 
supports advanced features like row-level security (RLS), nested entities, bulk loading, and 
file uploads via MinIO/Ceph S3-compatible storage.

This is a single-module Maven project with a PostgreSQL registry database as the primary data store.

---

## Build Commands

```bash
# Compile and run unit tests (fast):
mvn clean package

# Full build with Nexus profile:
mvn clean package -P nexus

# Build without any tests:
mvn clean package -DskipTests

# Run the application locally:
mvn spring-boot:run -Dspring-boot.run.profiles=local -P nexus

# or after building:
java -jar target/registry-rest-api-*.jar

# Code quality: checkstyle
mvn checkstyle:check

# Code coverage report:
mvn clean test jacoco:report
# Report: target/site/jacoco/index.html
```

---

## Test Commands

### Unit Tests (`*Test.java` under `src/test/java`)

Processed by **maven-surefire-plugin**.

```bash
# Run all unit tests:
mvn test

# Run a single test class:
mvn test -Dtest=DynamicSearchServiceTest

# Run a single test method:
mvn test -Dtest="DynamicSearchServiceTest#shouldPerformSearch"

# Run tests matching a pattern:
mvn test -Dtest="*Dynamic*"
```

---

## Code Style Guidelines

### Language & Tooling

- **Java 21** — use modern features (records for value objects, sealed classes where appropriate,
  text blocks for multi-line strings).
- **Spring Boot 4.1.x** — prefer constructor injection with `@RequiredArgsConstructor` (if using
  Lombok) or explicit constructors.
- **Google Java Style** — enforced via `maven-checkstyle-plugin` (config: `google_checks.xml`).
- **PostgreSQL** — JDBC connections; dynamic SQL generation from metadata.
- **S3-compatible Storage** — MinIO/Ceph integration via `ddm-ceph-client`.

### Naming Conventions

| Element | Style | Example |
|---|---|---|
| Classes/Interfaces | `PascalCase` | `DynamicSearchService` |
| Methods/fields | `camelCase` | `performSearch` |
| Constants | `UPPER_SNAKE_CASE` | `REGISTRY_SCHEMA` |
| Packages | `lowercase.dotted` | `com.epam.digital.data.platform.meta.restapi` |
| Unit test class | suffix `Test` | `DynamicSearchServiceTest` |

### Package Structure

Base package: `com.epam.digital.data.platform.meta.restapi`

```
controller/        — @RestController REST endpoints (CRUD, search, bulk load, nested, etc.)
service/           — @Service business logic (read, write, search, nested, bulk operations)
handler/           — Internal handlers for queries and row conversion
loader/            — Metadata loading and schema inspection at startup
registry/          — Domain models (EntityDefinition, ColumnDefinition, RlsRule, etc.)
config/            — @Configuration classes (datasources, OpenAPI, audit, etc.)
security/          — Permission validation and RLS interceptors
advice/            — @ControllerAdvice and AOP aspects
audit/             — Audit event logging
exception/         — Custom exceptions and exception handlers
filter/            — HTTP filters (header validation, etc.)
```

### Imports

1. Project-local classes (`com.epam.digital.*`)
2. External library classes (Spring, PostgreSQL, S3, etc.)
3. JDK classes (`java.*`, `jakarta.*`)
4. Static imports last (test files: `Assertions.*`, `Mockito.*`)

Avoid wildcard imports.

### Dependency Injection

Use **constructor injection** for all dependencies. Spring will auto-wire them.

```java
@Service
@RequiredArgsConstructor
public class DynamicSearchService {
  private final DynamicSearchHandler searchHandler;
  private final EntityRegistry entityRegistry;
}
```

Or use explicit constructor:

```java
@Service
public class DynamicSearchService {
  private final DynamicSearchHandler searchHandler;
  
  public DynamicSearchService(DynamicSearchHandler searchHandler) {
    this.searchHandler = searchHandler;
  }
}
```

Never use `@Autowired` field injection.

### Type Annotations & Generics

- Use standard JDK generics (`List<T>`, `Optional<T>`, `Map<K,V>`, `Set<T>`). No Guava collections.
- Java records can be used for immutable value objects.
- Prefer `var` for local variables when type is clear from context.

### Logging

Use SLF4J via Lombok's `@Slf4j`. Follow this level convention:

| Level | When |
|---|---|
| `log.info(...)` | Method entry/exit at business level |
| `log.debug(...)` | Internal execution steps, state changes |
| `log.warn(...)` | Non-fatal issues (e.g., document not found) |
| `log.error(...)` | Unexpected exceptions or failures |

Log entry/exit of public service methods at `info` level with relevant IDs (e.g., app ID, step ID).

### Error Handling

- Let PostgreSQL/JDBC exceptions bubble up (they are handled by ddm-starter-error-handler).
- Return appropriate HTTP status codes: 200 OK, 201 Created, 204 No Content, 400 Bad Request, 404
  Not Found, 409 Conflict, 500 Internal Server Error.
- DDM error handler provides consistent error response format with traceId.

### Domain Models

Registry domain models (`EntityDefinition`, `ColumnDefinition`, `RlsRule`, `NestedDefinition`, etc.) 
are loaded from PostgreSQL metadata at application startup. These are read-only POJOs representing 
the schema structure. Use Lombok annotations (`@Data`, `@Builder`, etc.) to reduce boilerplate.
Model classes are excluded from code coverage requirements (see pom.xml
`<sonar.coverage.exclusions>`).

### OpenAPI Annotations

Use SpringDoc OpenAPI annotations to generate API documentation:

```java
@GetMapping("/{entityName}/{id}")
@Operation(summary = "Fetch entity by ID")
@ApiResponse(responseCode = "200", description = "Entity found")
@ApiResponse(responseCode = "404", description = "Entity not found")
public Map<String, Object> getEntity(@PathVariable String entityName, @PathVariable String id) {
  // ...
}
```

Swagger UI auto-generated at `/swagger-ui.html`.

---

## Testing Conventions

### Unit Tests

Test service/business logic in isolation. Mock repositories and external dependencies.

```java
@ExtendWith(MockitoExtension.class)
class DynamicSearchServiceTest {
  @InjectMocks DynamicSearchService service;
  @Mock DynamicSearchHandler searchHandler;
  
  @Test
  void shouldPerformSearch() {
    var searchResult = new SearchResult(/* ... */);
    doReturn(searchResult).when(searchHandler).search(any());
    
    var result = service.search(any());
    
    assertThat(result).isNotNull();
    verify(searchHandler).search(any());
  }
}
```

- Use `doReturn(…).when(mock).method(…)` or `when(…).thenReturn(…)` interchangeably.
- Use `doThrow(…).when(mock).method(…)` for exception scenarios.
- Assert with `assertThat(…)` (AssertJ).
- Use `ArgumentCaptor` to verify argument values passed to mocks.
- One behavior per test; descriptive test names (e.g., `shouldPerformSearch()`).

---

## Configuration & Profiles

| Profile | Purpose | Config file |
|---|---|---|
| *(default)* | Production / k8s | `application.yaml` |
| `local` | Local development | `application-local.yaml` |

### Key Configuration Properties

The service expects PostgreSQL connection configuration via environment variables or K8s secrets:

```yaml
spring:
  application:
    name: registry-rest-api
  datasource:
    url: jdbc:postgresql://${DB_HOST}:${DB_PORT}/${DB_NAME}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
```

### Local Development

Prerequisites:
- Java 21 JDK
- Maven 3.8+
- PostgreSQL database access (or port-forward to remote)
- MinIO / Ceph S3-compatible storage access (for file uploads)

#### Setup Steps

1. **Port-forward PostgreSQL** (if running remote):
   ```bash
   kubectl port-forward svc/postgresql 5433:5432 -n <registry-namespace>
   ```

2. **Configure `application-local.yaml`** with local values:
   - PostgreSQL connection details and SSL certificates
   - MinIO/Ceph endpoints and credentials
   - See `README.md` for detailed placeholder mappings

3. **Run the application**:
   ```bash
   mvn spring-boot:run -Dspring-boot.run.profiles=local -P nexus
   ```

   Application starts on `http://localhost:8080`
   - OpenAPI UI: `http://localhost:8080/openapi`
   - Health check: `http://localhost:8080/actuator/health`

## Troubleshooting

### PostgreSQL Connection Error

```
SQLException: Connection refused
```

- **Check**: Is port-forward active? `kubectl port-forward svc/postgresql 5433:5432`
- **Check**: Correct host/port in `application-local.yaml`
- **Check**: SSL certificate paths are valid

### Build Hangs on Checkstyle

- Run `mvn clean` to clear cache
- Run `mvn checkstyle:check` in isolation to see violations

### Dynamic Metadata Not Loaded

- Verify the registry schema and public schema are accessible to the configured database role
- Check logs for `MetadataLoader` initialization errors